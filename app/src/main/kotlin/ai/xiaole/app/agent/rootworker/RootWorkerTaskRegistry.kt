package ai.xiaole.app.agent.rootworker

import java.util.UUID

/**
 * worker 任务注册表：内存元数据、准入控制、去重、取消、墓碑查询。
 *
 * 设计依据：阶段 1–3 修正案 §2。语义要点：
 * - **只存内存**：worker 死亡即任务归属丢失（设备重启不恢复）；终态事实落 spool sidecar。
 * - **非终态条目永不淘汰**；淘汰只作用于终态元数据，产生墓碑（`TASK_EVICTED`/`TASK_RESULT_EXPIRED`）。
 * - **显式 `NotFound` 与墓碑严格区分**（对账决策表的第 2/3 条依赖此区分）。
 * - `INTERRUPTED`/`OUTCOME_UNKNOWN` 由 App 对账派生，本类永不产生。
 * - 取消粘滞：`CANCELLED` 一经确认不被晚到完成/超时覆盖（[RootWorkerTaskTransitions]）。
 */
internal class RootWorkerTaskRegistry(
    private val workerInstanceId: String = UUID.randomUUID().toString(),
    private val capacity: Int = 64,
    private val tombstoneTtlMs: Long = 7L * 24 * 60 * 60 * 1000,
) {
    private val records = linkedMapOf<TaskKey, Record>()
    private val tombstones = linkedMapOf<TaskKey, Tombstone>()
    private var generation = 0L

    /** 入册结果：接受（含幂等去重）/ 冲突最小信封 / 容量拒收。 */
    sealed interface Admission {
        data class Accepted(val result: RootWorkerResult) : Admission
        data class Duplicate(val result: RootWorkerResult) : Admission
        data class Conflict(val envelope: RootWorkerResult) : Admission
        data object RejectedCapacity : Admission
    }

    /** 迁移结果：成功 / 键不存在 / 陈旧 generation（分码，不混同）。 */
    sealed interface UpdateOutcome {
        data class Updated(val result: RootWorkerResult) : UpdateOutcome
        data object NotFound : UpdateOutcome
        data object StaleGeneration : UpdateOutcome
    }

    @Synchronized
    fun accept(request: RootWorkerRequest, nowElapsedRealtimeMs: Long = 0L): Admission {
        val taskKey = TaskKey(request.ownerUid, request.androidUserId, request.sourceType, request.sourceTaskId)
        val existing = records[taskKey]
        val digest = request.contentDigest
        if (existing != null) {
            return if (existing.payloadDigest != digest) {
                Admission.Conflict(
                    RootWorkerResult.conflictEnvelope(
                        request.ownerUid, request.androidUserId, request.sourceType, request.sourceTaskId,
                    ),
                )
            } else {
                Admission.Duplicate(existing.result)
            }
        }
        if (records.size >= capacity) {
            return Admission.RejectedCapacity
        }
        val record = Record(
            payloadDigest = digest,
            result = RootWorkerResult(
                ownerUid = request.ownerUid,
                androidUserId = request.androidUserId,
                sourceType = request.sourceType,
                sourceTaskId = request.sourceTaskId,
                workerInstanceId = workerInstanceId,
                workerTaskId = UUID.randomUUID().toString(),
                generation = ++generation,
                state = RootWorkerTaskState.ACCEPTED,
                reasonCode = RootWorkerReasonCodes.TASK_ACCEPTED,
            ),
        )
        records[taskKey] = record
        // 入册即清理过期墓碑（保留顺序约束由墓碑 TTL ≥ 对账窗口保证）。
        purgeExpiredTombstones(nowElapsedRealtimeMs)
        return Admission.Accepted(record.result)
    }

    @Synchronized
    fun markRunning(key: Key, workerTaskId: String, taskGeneration: Long): UpdateOutcome =
        transition(key, workerTaskId, taskGeneration) { current ->
            if (!RootWorkerTaskTransitions.canStart(current.state)) null
            else current.with(state = RootWorkerTaskState.RUNNING, reasonCode = RootWorkerReasonCodes.TASK_RUNNING)
        }

    @Synchronized
    fun complete(key: Key, workerTaskId: String, taskGeneration: Long, exitCode: Int): UpdateOutcome =
        transition(key, workerTaskId, taskGeneration) { current ->
            val next = RootWorkerTaskTransitions.completeNext(current.state, exitCode) ?: return@transition null
            current.with(
                state = next,
                exitCode = if (next == RootWorkerTaskState.SUCCEEDED || next == RootWorkerTaskState.FAILED) exitCode else current.exitCode,
                reasonCode = when (next) {
                    RootWorkerTaskState.CANCELLED -> RootWorkerReasonCodes.TASK_CANCELLED
                    RootWorkerTaskState.SUCCEEDED -> RootWorkerReasonCodes.TASK_SUCCEEDED
                    else -> RootWorkerReasonCodes.TASK_EXIT_NONZERO
                },
            )
        }

    /** deadline/会话寿命到点杀进程组 ⇒ TIMED_OUT（CANCELLED 粘滞时不覆盖）。 */
    @Synchronized
    fun markTimedOut(key: Key, workerTaskId: String, taskGeneration: Long): UpdateOutcome =
        transition(key, workerTaskId, taskGeneration) { current ->
            if (!RootWorkerTaskTransitions.canTimeOut(current.state)) null
            else current.with(state = RootWorkerTaskState.TIMED_OUT, reasonCode = RootWorkerReasonCodes.TASK_TIMED_OUT)
        }

    @Synchronized
    fun cancel(key: Key): UpdateOutcome {
        val taskKey = taskKeyOf(key)
        val record = records[taskKey] ?: return UpdateOutcome.NotFound
        val next = RootWorkerTaskTransitions.cancelNext(record.result.state) ?: return UpdateOutcome.Updated(record.result)
        val updated = record.copy(
            result = record.result.with(
                state = next,
                reasonCode = if (next == RootWorkerTaskState.CANCEL_REQUESTED) {
                    RootWorkerReasonCodes.TASK_CANCEL_REQUESTED
                } else {
                    RootWorkerReasonCodes.TASK_CANCELLED
                },
            ),
        )
        records[taskKey] = updated
        return UpdateOutcome.Updated(updated.result)
    }

    /** 取消未确认（无法验证进程组是否终止）：保持非终态并标注，由 App 对账派生终态。 */
    @Synchronized
    fun markCancelUnconfirmed(key: Key): UpdateOutcome {
        val taskKey = taskKeyOf(key)
        val record = records[taskKey] ?: return UpdateOutcome.NotFound
        if (RootWorkerTaskTransitions.isTerminal(record.result.state)) return UpdateOutcome.Updated(record.result)
        val updated = record.copy(
            result = record.result.with(reasonCode = RootWorkerReasonCodes.TASK_CANCEL_UNCONFIRMED),
        )
        records[taskKey] = updated
        return UpdateOutcome.Updated(updated.result)
    }

    /** 查询：显式区分 Found / Tombstone / NotFound（供对账决策表逐格分类）。 */
    @Synchronized
    fun query(key: Key, nowElapsedRealtimeMs: Long = 0L): RootWorkerQueryResult {
        val taskKey = taskKeyOf(key)
        purgeExpiredTombstones(nowElapsedRealtimeMs)
        records[taskKey]?.let { return RootWorkerQueryResult.Found(it.result) }
        tombstones[taskKey]?.let { return RootWorkerQueryResult.Tombstone(it.reasonCode) }
        return RootWorkerQueryResult.NotFound
    }

    /**
     * 终态元数据淘汰（LRU，仅终态）：转为墓碑，`query` 返回 `TASK_EVICTED`；
     * 非终态条目永不淘汰。sidecar TTL 过期由调用方以 [expireResult] 标注。
     */
    @Synchronized
    fun evictTerminal(maxRetained: Int, nowElapsedRealtimeMs: Long = 0L): Int {
        purgeExpiredTombstones(nowElapsedRealtimeMs)
        var evicted = 0
        val iterator = records.entries.iterator()
        while (records.size > maxRetained && iterator.hasNext()) {
            val entry = iterator.next()
            if (!RootWorkerTaskTransitions.isTerminal(entry.value.result.state)) continue
            tombstones[entry.key] = Tombstone(RootWorkerReasonCodes.TASK_EVICTED, nowElapsedRealtimeMs)
            iterator.remove()
            evicted++
        }
        return evicted
    }

    /** 终态 sidecar 已过期（结果被 TTL 清理）：转 `TASK_RESULT_EXPIRED` 墓碑。 */
    @Synchronized
    fun expireResult(key: Key, nowElapsedRealtimeMs: Long = 0L) {
        val taskKey = taskKeyOf(key)
        if (records.remove(taskKey) != null || tombstones.containsKey(taskKey)) {
            tombstones[taskKey] = Tombstone(RootWorkerReasonCodes.TASK_RESULT_EXPIRED, nowElapsedRealtimeMs)
        }
    }

    @Synchronized
    fun activeCount(): Int = records.count { !RootWorkerTaskTransitions.isTerminal(it.value.result.state) }

    private fun transition(
        key: Key,
        workerTaskId: String,
        taskGeneration: Long,
        transform: (RootWorkerResult) -> RootWorkerResult?,
    ): UpdateOutcome {
        val taskKey = taskKeyOf(key)
        val record = records[taskKey] ?: return UpdateOutcome.NotFound
        if (record.result.workerTaskId != workerTaskId || record.result.generation != taskGeneration) {
            return UpdateOutcome.StaleGeneration
        }
        val next = transform(record.result) ?: return UpdateOutcome.Updated(record.result)
        records[taskKey] = record.copy(result = next)
        return UpdateOutcome.Updated(next)
    }

    private fun purgeExpiredTombstones(nowElapsedRealtimeMs: Long) {
        if (nowElapsedRealtimeMs <= 0L) return
        tombstones.entries.removeAll { (_, tombstone) ->
            nowElapsedRealtimeMs - tombstone.createdAtMs > tombstoneTtlMs
        }
    }

    private fun taskKeyOf(key: Key): TaskKey =
        TaskKey(key.ownerUid, key.androidUserId, key.sourceType, key.sourceTaskId)

    /** 任务键（四元）：身份部分派生自 `Binder.getCallingUid()`/UserHandle，绝不取自请求字段。 */
    data class Key(
        val ownerUid: Int,
        val androidUserId: Int,
        val sourceType: String,
        val sourceTaskId: String,
    )

    private data class Record(
        val payloadDigest: String,
        val result: RootWorkerResult,
    )

    private data class Tombstone(
        val reasonCode: String,
        val createdAtMs: Long,
    )

    private data class TaskKey(
        val ownerUid: Int,
        val androidUserId: Int,
        val sourceType: String,
        val sourceTaskId: String,
    )
}
