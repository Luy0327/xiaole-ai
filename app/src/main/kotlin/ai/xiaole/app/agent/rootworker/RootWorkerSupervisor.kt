package ai.xiaole.app.agent.rootworker

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * 薄监督者：worker 进程内唯一的子进程启动点（架构测试白名单成员）。
 *
 * 设计依据：修正案 §3"迁移形态：薄监督者 + 子进程入口"——
 * - 任务以独立进程组执行，取消 = 杀整组（`setsid`/`setpgid` 语义由本类负责）；
 * - 工具入口（VirtualDisplayCommandMain / PhoneCommandMain 等）作为子进程入口执行，
 *   不在 worker 主线程加载工具代码——工具崩溃只损单任务；
 * - deadline 到点杀进程组 ⇒ `TIMED_OUT`；
 * - `libxiaole_pty.so` 经 `applicationInfo.nativeLibraryDir` 定位（Root 终端会话）。
 *
 * [ProcessLauncher] 可注入以便 JVM 单元测试。
 */
internal class RootWorkerSupervisor(
    private val launcher: ProcessLauncher = SystemProcessLauncher(),
    private val nativeLibraryDir: File? = null,
) : AutoCloseable {

    /** 子进程入口规格（工具入口以类名调度，不在 worker 主线程加载）。 */
    sealed interface Entry {
        data class FixedCommand(val script: String) : Entry
        data class SubprocessMain(val className: String, val args: List<String>) : Entry
        data class SessionShell(val cols: Int, val rows: Int) : Entry
    }

    interface ProcessLauncher {
        /** 以独立进程组启动；返回的 [LaunchedProcess.destroyGroup] 杀整组。 */
        fun launch(entry: Entry, ptyLibrary: File?): LaunchedProcess
    }

    interface LaunchedProcess {
        val processId: Long
        fun waitFor(timeoutMs: Long): Int?
        fun destroyGroup()
        fun writeInput(bytes: ByteArray)
        /** 会话输出流（泵读取）；一次性任务可不实现（返回 null）。 */
        fun openOutput(): java.io.InputStream? = null
    }

    private val active = ConcurrentHashMap<String, LaunchedProcess>()
    private val sessions = ConcurrentHashMap<String, SessionChannel>()

    /** 会话通道：长驻进程 + 泵线程缓冲输出（pull 模型经 [readOutput] 供给）。 */
    class SessionChannel internal constructor(
        val taskId: String,
        val process: RootWorkerSupervisor.LaunchedProcess,
    ) {
        internal val buffer = java.io.ByteArrayOutputStream()
        @Volatile internal var eof = false
        @Volatile internal var exitCode: Int? = null
        internal val lock = Object()
    }

    /** 执行任务（独立进程组）；deadlineMs 到点杀组，返回退出码或 null（超时）。 */
    fun run(
        taskId: String,
        entry: Entry,
        deadlineElapsedRealtimeMs: Long?,
        nowElapsed: () -> Long,
        input: ByteArray? = null,
    ): RunOutcome {
        val process = runCatching { launcher.launch(entry, ptyLibrary()) }
            .getOrElse { return RunOutcome.LaunchFailed(it.message ?: "launch-failed") }
        active[taskId] = process
        try {
            if (input != null) {
                runCatching { process.writeInput(input) }
            }
            val budget = deadlineElapsedRealtimeMs?.let { it - nowElapsed() } ?: Long.MAX_VALUE
            val exit = process.waitFor(budget.coerceAtLeast(0L))
            return if (exit == null) {
                process.destroyGroup()
                RunOutcome.TimedOut
            } else {
                RunOutcome.Exited(exit)
            }
        } finally {
            active.remove(taskId)
        }
    }

    /**
     * 打开会话（长驻进程组）：泵线程持续把 stdout 收入缓冲；输入经 [writeSessionInput]；
     * 读取经 [readSessionOutput]（pull 模型）；关闭经 [cancel]（杀进程组）。
     */
    fun openSession(taskId: String, entry: Entry): SessionChannel? {
        if (sessions.containsKey(taskId)) return sessions[taskId]
        val process = runCatching { launcher.launch(entry, ptyLibrary()) }.getOrNull() ?: return null
        val channel = SessionChannel(taskId, process)
        sessions[taskId] = channel
        thread(name = "xiaole-worker-session-$taskId", isDaemon = true) {
            try {
                val input = process.openOutput() ?: return@thread
                val chunk = ByteArray(4096)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    synchronized(channel.lock) {
                        channel.buffer.write(chunk, 0, read)
                        channel.lock.notifyAll()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                synchronized(channel.lock) {
                    channel.eof = true
                    channel.lock.notifyAll()
                }
            }
        }
        thread(name = "xiaole-worker-session-wait-$taskId", isDaemon = true) {
            val exit = runCatching { process.waitFor(Long.MAX_VALUE) }.getOrNull()
            synchronized(channel.lock) {
                channel.exitCode = exit
                channel.eof = true
                channel.lock.notifyAll()
            }
        }
        return channel
    }

    fun writeSessionInput(taskId: String, bytes: ByteArray): Boolean {
        val channel = sessions[taskId] ?: return false
        return runCatching { channel.process.writeInput(bytes) }.isSuccess
    }

    /** pull 读取：最多 maxBytes；阻塞至有数据或 EOF（等待上限 waitMs）。 */
    fun readSessionOutput(taskId: String, maxBytes: Int, waitMs: Long = 100L): ByteArray? {
        val channel = sessions[taskId] ?: return null
        synchronized(channel.lock) {
            if (channel.buffer.size() == 0 && !channel.eof) {
                runCatching { channel.lock.wait(waitMs) }
            }
            if (channel.buffer.size() == 0) return if (channel.eof) ByteArray(0) else null
            val count = minOf(maxBytes, channel.buffer.size())
            val out = ByteArray(count)
            val written = channel.buffer.toByteArray()
            System.arraycopy(written, 0, out, 0, count)
            channel.buffer.reset()
            channel.buffer.write(written, count, written.size - count)
            return out
        }
    }

    fun sessionExitCode(taskId: String): Int? = sessions[taskId]?.exitCode

    /** 取消：杀整组（幂等；已在终态的任务由注册表保护不被覆盖）。 */
    fun cancel(taskId: String): Boolean {
        val session = sessions.remove(taskId)
        val process = active.remove(taskId) ?: session?.process ?: return false
        process.destroyGroup()
        return true
    }

    fun activeCount(): Int = active.size

    private fun ptyLibrary(): File? = nativeLibraryDir?.let { File(it, "libxiaole_pty.so") }

    override fun close() {
        active.keys.toList().forEach { cancel(it) }
    }

    sealed interface RunOutcome {
        data class Exited(val exitCode: Int) : RunOutcome
        data object TimedOut : RunOutcome
        data class LaunchFailed(val reason: String) : RunOutcome
    }
}

/** 默认进程组发射器：`setsid` 包裹确保独立进程组，杀组用 `kill(-pgid)` 语义（destroyGroup）。 */
internal class SystemProcessLauncher(
    /** 子进程入口的 CLASSPATH（app sourceDir，由 worker 侧包上下文提供）。 */
    private val classPath: String? = null,
) : RootWorkerSupervisor.ProcessLauncher {
    private companion object {
        const val PID_MARKER = "__XIAOLE_PGID__"
        const val MAX_PID_MARKER_BYTES = 64
    }
    private fun readProcessGroupId(process: Process): Long {
        val input = process.inputStream
        val line = ByteArrayOutputStream(MAX_PID_MARKER_BYTES)
        val start = System.nanoTime()
        while (line.size() < MAX_PID_MARKER_BYTES && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(2)) {
            if (input.available() == 0) {
                if (!process.isAlive) break
                Thread.sleep(5)
                continue
            }
            val byte = input.read()
            if (byte < 0) break
            if (byte == '\n'.code) {
                val text = line.toString(Charsets.US_ASCII.name())
                val pid = text.takeIf { it.startsWith(PID_MARKER) }
                    ?.removePrefix(PID_MARKER)?.toIntOrNull()
                if (pid != null && pid > 1) return pid.toLong()
                break
            }
            line.write(byte)
        }
        throw java.io.IOException("未收到有效的进程组编号")
    }

    override fun launch(entry: RootWorkerSupervisor.Entry, ptyLibrary: File?): RootWorkerSupervisor.LaunchedProcess {
        val command = when (entry) {
            is RootWorkerSupervisor.Entry.FixedCommand -> listOf("sh", "-c", entry.script)
            is RootWorkerSupervisor.Entry.SubprocessMain -> listOf(
                "/system/bin/app_process",
                "/system/bin",
                entry.className,
            ) + entry.args
            is RootWorkerSupervisor.Entry.SessionShell -> listOf("sh", "-i")
        }
        val wrapped = listOf(
            "sh", "-c",
            "printf '${PID_MARKER}%s\\n' \"\$\$\" && exec \"\$@\"",
            "xiaole-process-group-launcher",
        ) + command
        val builder = ProcessBuilder(listOf("setsid") + wrapped)
            .redirectErrorStream(false)
        if (entry is RootWorkerSupervisor.Entry.SubprocessMain && classPath != null) {
            runCatching { builder.environment()["CLASSPATH"] = classPath }
        }
        val process = builder.start()
        val processId = try {
            readProcessGroupId(process)
        } catch (failure: Exception) {
            process.destroyForcibly()
            throw failure
        }
        return object : RootWorkerSupervisor.LaunchedProcess {
            override val processId: Long = processId

            override fun waitFor(timeoutMs: Long): Int? {
                val finished = if (timeoutMs == Long.MAX_VALUE) {
                    process.waitFor()
                    true
                } else {
                    process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                }
                return if (finished) process.exitValue() else null
            }

            override fun destroyGroup() {
                // pid() is not in every Android SDK; only issue the group signal after a verified positive PID.
                if (processId > 0L) {
                    runCatching {
                        ProcessBuilder("sh", "-c", "kill -TERM -$processId").start().waitFor()
                    }
                }
                runCatching { process.destroy() }
            }

            override fun writeInput(bytes: ByteArray) {
                process.outputStream.use { it.write(bytes) }
            }

            override fun openOutput(): java.io.InputStream? = process.inputStream
        }
    }
}
