package ai.xiaole.app.data.datastore

import ai.xiaole.app.agent.rootworker.RootTaskLedgerStorage
import ai.xiaole.app.agent.rootworker.RootTaskSubmissionLedger
import ai.xiaole.app.agent.rootworker.RootWorkerOpClass
import ai.xiaole.app.agent.rootworker.RootWorkerTaskState
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 提交台账的文件存储：原子整文件写（临时文件 + rename，沿用 `SettingsDataStore` 的整文件模式）。
 *
 * 追加语义 = 同键覆盖为最新记录；崩溃安全依赖 rename 原子性。
 * 格式：TSV 行（schemaVersion \t sourceType \t sourceTaskId \t submittedAt \t expectedInstanceId
 * \t opClass \t lastObservedState \t ackRecorded），不含命令正文。
 */
internal class RootTaskLedgerDataStore(
    private val file: File,
) : RootTaskLedgerStorage {
    private val lock = ReentrantLock()

    override fun append(entry: RootTaskSubmissionLedger.Entry) = lock.withLock {
        val current = readAllUnlocked().associateBy { it.sourceType to it.sourceTaskId }.toMutableMap()
        current[entry.sourceType to entry.sourceTaskId] = entry
        writeAll(current.values)
    }

    override fun readAll(): List<RootTaskSubmissionLedger.Entry> = lock.withLock { readAllUnlocked() }

    override fun remove(keys: List<Pair<String, String>>) = lock.withLock {
        val current = readAllUnlocked().associateBy { it.sourceType to it.sourceTaskId }.toMutableMap()
        keys.forEach { key -> current.remove(key) }
        writeAll(current.values)
    }

    private fun readAllUnlocked(): List<RootTaskSubmissionLedger.Entry> {
        if (!file.exists()) return emptyList()
        return file.readLines(StandardCharsets.UTF_8)
            .mapNotNull { line -> decode(line) }
    }

    private fun writeAll(entries: Collection<RootTaskSubmissionLedger.Entry>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(entries.joinToString("\n") { encode(it) }, StandardCharsets.UTF_8)
        if (!tmp.renameTo(file)) {
            // rename 原子性不可用的退化路径：先删后写（窗口内崩溃 = 上一版本或空，均安全）。
            file.delete()
            tmp.renameTo(file)
        }
    }

    private fun encode(entry: RootTaskSubmissionLedger.Entry): String = listOf(
        entry.schemaVersion.toString(),
        entry.sourceType,
        entry.sourceTaskId,
        entry.submittedAtMs.toString(),
        entry.expectedWorkerInstanceId,
        entry.opClass.name,
        entry.lastObservedState?.name ?: "",
        if (entry.ackRecorded) "1" else "0",
    ).joinToString("\t")

    private fun decode(line: String): RootTaskSubmissionLedger.Entry? {
        if (line.isBlank()) return null
        val parts = line.split('\t')
        if (parts.size != 8) return null
        return runCatching {
            RootTaskSubmissionLedger.Entry(
                sourceType = parts[1],
                sourceTaskId = parts[2],
                submittedAtMs = parts[3].toLong(),
                expectedWorkerInstanceId = parts[4],
                opClass = RootWorkerOpClass.valueOf(parts[5]),
                lastObservedState = parts[6].takeIf { it.isNotEmpty() }?.let(RootWorkerTaskState::valueOf),
                ackRecorded = parts[7] == "1",
                schemaVersion = parts[0].toInt(),
            )
        }.getOrNull()
    }
}
