package ai.xiaole.app.agent.rootworker

import java.io.Closeable
import java.io.File

/**
 * 结果 spool：每任务输出文件 + 终态 sidecar + 有界内联尾（修正案 §2"注册表有界 + 结果不内联"）。
 *
 * - 内联尾 16 KiB（[RootWorkerContract.MAX_INLINE_TAIL_BYTES]），其余写 spool 文件；
 * - **交付即删仅指输出文件**；终态 sidecar 保留至 TTL（对账决策表的证据）；
 * - 单流 1 MiB 截断（`outputTruncated`）、总量 256 MiB 上限；
 * - root 0600 语义由调用方（worker 进程）保证，本类尽力设置文件权限。
 */
internal class RootWorkerResultSpool(
    private val rootDir: File,
    private val maxStreamBytes: Long = 1024L * 1024L,
    private val totalBudgetBytes: Long = 256L * 1024L * 1024L,
    private val sidecarTtlMs: Long = 7L * 24 * 60 * 60 * 1000,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Captured(
        val inlineTail: ByteArray,
        val outputSpoolId: String?,
        val outputTruncated: Boolean,
    )

    private val spoolDir get() = File(rootDir, "spool")
    private val sidecarDir get() = File(rootDir, "sidecar")

    /** 记录输出：超出内联尾的部分写 spool 文件；超单流上限截断。 */
    fun capture(taskKey: String, stdout: ByteArray): Captured {
        val truncated = stdout.size.toLong() > maxStreamBytes
        val bounded = if (truncated) stdout.copyOf(maxStreamBytes.toInt()) else stdout
        val tailStart = bounded.size.coerceAtMost(RootWorkerContract.MAX_INLINE_TAIL_BYTES)
        val inlineTail = bounded.copyOfRange(bounded.size - tailStart, bounded.size)
        val spoolId = if (bounded.size > RootWorkerContract.MAX_INLINE_TAIL_BYTES) {
            spoolDir.mkdirs()
            val spool = File(spoolDir, "${sanitized(taskKey)}.out")
            spool.writeBytes(bounded)
            setOwnerOnly(spool)
            enforceBudget()
            spool.name
        } else {
            null
        }
        return Captured(inlineTail = inlineTail, outputSpoolId = spoolId, outputTruncated = truncated)
    }

    /** 交付即删：只删输出文件，sidecar 保留。 */
    fun markDelivered(spoolId: String?) {
        spoolId ?: return
        File(spoolDir, spoolId).delete()
    }

    /** 终态事实落 sidecar（状态/退出码/原因/时间戳），TTL 后可由 expireResult 归档为墓碑。 */
    fun writeTerminalSidecar(taskKey: String, state: RootWorkerTaskState, exitCode: Int, reasonCode: String) {
        sidecarDir.mkdirs()
        val sidecar = File(sidecarDir, "${sanitized(taskKey)}.terminal")
        sidecar.writeText("$state\t$exitCode\t$reasonCode\t${now()}")
        setOwnerOnly(sidecar)
    }

    fun readTerminalSidecar(taskKey: String): Triple<RootWorkerTaskState, Int, String>? {
        val sidecar = File(sidecarDir, "${sanitized(taskKey)}.terminal")
        if (!sidecar.exists()) return null
        val parts = runCatching { sidecar.readText().split('\t') }.getOrNull() ?: return null
        if (parts.size < 3) return null
        val state = runCatching { RootWorkerTaskState.valueOf(parts[0]) }.getOrNull() ?: return null
        return Triple(state, parts[1].toIntOrNull() ?: -1, parts[2])
    }

    fun isSidecarExpired(taskKey: String): Boolean {
        val sidecar = File(sidecarDir, "${sanitized(taskKey)}.terminal")
        if (!sidecar.exists()) return false
        val writtenAt = runCatching { sidecar.readText().split('\t')[3].toLong() }.getOrNull() ?: return false
        return now() - writtenAt > sidecarTtlMs
    }

    /** 清理：过期 sidecar 与孤儿 spool（总量预算约束）。 */
    fun purgeExpired(): Int {
        var purged = 0
        sidecarDir.listFiles()?.forEach { file ->
            val writtenAt = runCatching { file.readText().split('\t')[3].toLong() }.getOrNull() ?: return@forEach
            if (now() - writtenAt > sidecarTtlMs) {
                file.delete()
                purged++
            }
        }
        return purged
    }

    private fun enforceBudget() {
        val files = spoolDir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        val byAge = files.sortedBy { it.lastModified() }
        var index = 0
        while (total > totalBudgetBytes && index < byAge.size) {
            val file = byAge[index++]
            total -= file.length()
            file.delete()
        }
    }

    private fun sanitized(taskKey: String): String =
        taskKey.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)

    private fun setOwnerOnly(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
        }
    }
}

/** 任务输出的持有句柄（传输层映射为 `ParcelFileDescriptor`）。 */
internal class SpoolOutputHandle(
    val spoolId: String,
    val file: File,
) : Closeable {
    override fun close() {
        file.delete()
    }
}
