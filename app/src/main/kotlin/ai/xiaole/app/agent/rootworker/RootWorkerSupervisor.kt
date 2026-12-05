package ai.xiaole.app.agent.rootworker

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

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
    }

    private val active = ConcurrentHashMap<String, LaunchedProcess>()

    /** 执行任务（独立进程组）；deadlineMs 到点杀组，返回退出码或 null（超时）。 */
    fun run(taskId: String, entry: Entry, deadlineElapsedRealtimeMs: Long?, nowElapsed: () -> Long): RunOutcome {
        val process = runCatching { launcher.launch(entry, ptyLibrary()) }
            .getOrElse { return RunOutcome.LaunchFailed(it.message ?: "launch-failed") }
        active[taskId] = process
        try {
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

    /** 取消：杀整组（幂等；已在终态的任务由注册表保护不被覆盖）。 */
    fun cancel(taskId: String): Boolean {
        val process = active.remove(taskId) ?: return false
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
internal class SystemProcessLauncher : RootWorkerSupervisor.ProcessLauncher {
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
        val process = ProcessBuilder(listOf("setsid") + command)
            .redirectErrorStream(false)
            .start()
        return object : RootWorkerSupervisor.LaunchedProcess {
            override val processId: Long = runCatching { process.pid() }.getOrDefault(-1L)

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
                // setsid 使子进程成为新进程组组长：杀负 pid 即杀整组
                runCatching {
                    ProcessBuilder("sh", "-c", "kill -TERM -$processId").start().waitFor()
                }
                runCatching { process.destroy() }
            }

            override fun writeInput(bytes: ByteArray) {
                process.outputStream.use { it.write(bytes) }
            }
        }
    }
}
