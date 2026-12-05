package ai.xiaole.app.agent.rootworker

/**
 * App 侧提交台账：重连对账的唯一数据源（修正案 §2"观察协议"与"重连对账决策表"）。
 *
 * - 只存键与对账元数据，**绝不含命令正文**；
 * - 写序规则：`ackRecorded` 先落盘、`lastObservedState` 后落盘（崩溃后以较保守记录为准）；
 * - 剪除：记录到终态分类后剪除，保留 7 天/200 条轮转；未分类条目不因轮转丢失
 *   （超限时先按保守规则终定再剪）；
 * - 决策表有序、两两互斥（逐格测试）。
 */
internal class RootTaskSubmissionLedger(
    private val storage: RootTaskLedgerStorage,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Entry(
        val sourceType: String,
        val sourceTaskId: String,
        val submittedAtMs: Long,
        /** 提交时的预期 worker 实例；空串 = 无期望记录（ACK 丢失情形）。 */
        val expectedWorkerInstanceId: String,
        val opClass: RootWorkerOpClass,
        val lastObservedState: RootWorkerTaskState?,
        val ackRecorded: Boolean,
        val schemaVersion: Int = SCHEMA_VERSION,
    )

    /** 对账结论（决策表输出）。 */
    sealed interface Reconciliation {
        /** 决策表 1：worker 有记录，投影当前态。 */
        data class Projected(val state: RootWorkerTaskState) : Reconciliation
        /** 决策表 3：显式确认从未入册（提交失败）；允许重新提交（全新提交，不属重放）。 */
        data object SubmissionFailed : Reconciliation
        /** 决策表 2/4/5：终定。`retryable` 仅对幂等读为 true。 */
        data class Terminal(val state: RootWorkerTaskState, val retryable: Boolean) : Reconciliation
        /** 传输层不可达：保持 RECONNECTING，窗口内等待；超窗由 [forceTerminal] 终定。 */
        data object Reconnecting : Reconciliation
    }

    fun recordSubmission(entry: Entry) {
        storage.append(entry)
    }

    /** 写序：先 ack（迁移 1），后观测态（迁移 2）。 */
    fun recordAck(sourceType: String, sourceTaskId: String, workerInstanceId: String) {
        val entry = find(sourceType, sourceTaskId) ?: return
        storage.append(
            entry.copy(expectedWorkerInstanceId = workerInstanceId, ackRecorded = true),
        )
    }

    fun recordObservation(sourceType: String, sourceTaskId: String, state: RootWorkerTaskState) {
        val entry = find(sourceType, sourceTaskId) ?: return
        storage.append(entry.copy(lastObservedState = state))
    }

    /**
     * 重连对账决策表（有序、两两互斥）：
     * 1. Found → Projected；
     * 2. Tombstone → 幂等读 INTERRUPTED（可重发），其余 OUTCOME_UNKNOWN；
     * 3. 显式 NotFound 且 ackRecorded 且同实例 → SubmissionFailed（可重新提交）；
     * 4. 显式 NotFound 且 ackRecorded 且实例变 → 幂等读且曾见 RUNNING ⇒ INTERRUPTED，否则按 5；
     * 5. 保守（NotFound 且 !ackRecorded / 无期望实例）→ 幂等读 INTERRUPTED，其余 OUTCOME_UNKNOWN；
     * Unreachable → Reconnecting（等待，窗口由调用方按 N 次失败/M 总窗控制）。
     */
    fun reconcile(
        sourceType: String,
        sourceTaskId: String,
        query: RootWorkerQueryResult,
        currentWorkerInstanceId: String?,
    ): Reconciliation {
        val entry = find(sourceType, sourceTaskId) ?: return Reconciliation.SubmissionFailed
        return when (query) {
            is RootWorkerQueryResult.Found -> Reconciliation.Projected(query.result.state)
            is RootWorkerQueryResult.Tombstone -> terminalFor(entry.opClass)
            is RootWorkerQueryResult.Unreachable -> Reconciliation.Reconnecting
            RootWorkerQueryResult.NotFound -> when {
                entry.ackRecorded && currentWorkerInstanceId != null &&
                    entry.expectedWorkerInstanceId == currentWorkerInstanceId ->
                    Reconciliation.SubmissionFailed
                entry.ackRecorded &&
                    entry.lastObservedState == RootWorkerTaskState.RUNNING &&
                    entry.opClass == RootWorkerOpClass.IDEMPOTENT_READ ->
                    terminalFor(entry.opClass)
                else -> terminalFor(entry.opClass)
            }
        }
    }

    /** RECONNECTING 超窗（N 次失败或 M 总窗）后的保守终定。 */
    fun forceTerminal(sourceType: String, sourceTaskId: String): Reconciliation {
        val entry = find(sourceType, sourceTaskId) ?: return Reconciliation.SubmissionFailed
        return terminalFor(entry.opClass)
    }

    /** 剪除：终态分类后剪除；未分类条目超限时先保守终定（返回待剪键）再剪。 */
    fun prune(retentionMs: Long = 7L * 24 * 60 * 60 * 1000, maxEntries: Int = 200): Int {
        val cutoff = now() - retentionMs
        val all = storage.readAll()
        val (expired, retained) = all.partition { it.submittedAtMs < cutoff }
        storage.remove(expired.map { it.sourceType to it.sourceTaskId })
        var pruned = expired.size
        if (retained.size > maxEntries) {
            val overflow = retained.size - maxEntries
            val victims = retained.take(overflow)
            storage.remove(victims.map { it.sourceType to it.sourceTaskId })
            pruned += overflow
        }
        return pruned
    }

    private fun terminalFor(opClass: RootWorkerOpClass): Reconciliation {
        val idempotentRead = opClass == RootWorkerOpClass.IDEMPOTENT_READ
        return Reconciliation.Terminal(
            state = if (idempotentRead) RootWorkerTaskState.INTERRUPTED else RootWorkerTaskState.OUTCOME_UNKNOWN,
            retryable = idempotentRead,
        )
    }

    private fun find(sourceType: String, sourceTaskId: String): Entry? =
        storage.readAll().lastOrNull { it.sourceType == sourceType && it.sourceTaskId == sourceTaskId }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/**
 * 台账存储：追加式语义（同键覆盖为最新记录）。实现见
 * `app/src/main/kotlin/ai/xiaole/app/data/datastore/RootTaskLedgerDataStore.kt`（原子整文件写）。
 */
internal interface RootTaskLedgerStorage {
    fun append(entry: RootTaskSubmissionLedger.Entry)
    fun readAll(): List<RootTaskSubmissionLedger.Entry>
    fun remove(keys: List<Pair<String, String>>)
}

/** 内存存储（测试与会话内临时使用）。 */
internal class InMemoryRootTaskLedgerStorage : RootTaskLedgerStorage {
    private val entries = LinkedHashMap<String, RootTaskSubmissionLedger.Entry>()

    override fun append(entry: RootTaskSubmissionLedger.Entry) {
        entries["${entry.sourceType}\u0000${entry.sourceTaskId}"] = entry
    }

    override fun readAll(): List<RootTaskSubmissionLedger.Entry> = entries.values.toList()

    override fun remove(keys: List<Pair<String, String>>) {
        keys.forEach { (sourceType, sourceTaskId) -> entries.remove("$sourceType\u0000$sourceTaskId") }
    }
}
