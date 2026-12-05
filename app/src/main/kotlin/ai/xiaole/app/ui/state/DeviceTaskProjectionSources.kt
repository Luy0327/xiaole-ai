package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.ChatTaskId
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskRun
import org.json.JSONObject

/**
 * T2.6 统一任务投影装配层（design_draft §5.1.1 记录生命周期 / 首批最小实现约束）：
 * 从三类事实源取键，供后续 P35 收件箱统一消费 [DeviceTaskProjection]。
 *
 * 不变式：只汇聚 `(sourceType, sourceTaskId)` **关联键**；状态一律回源查询，禁止第二份状态源。
 * DB/Store 的实际读取由调用方注入 lambda（本层保持纯 JVM 可测）。
 *
 * 键语义：
 * - chat（活跃 run / 归档、结果记录）→ sourceTaskId = ChatTaskId 值：
 *   run 的 EntryHandoff payload 可解析时用 [AgentUiHandoffPayload.taskIdOrFallback]（旧 payload
 *   taskId 为空 → `(payload.conversationId, runId)` 单 Run Task）；无 payload 时
 *   [ChatTaskId.legacyFallback] `(conversationId, runId)`。
 * - scheduled → sourceType=[SOURCE_TYPE_SCHEDULED_TASK]，sourceTaskId = [ScheduledTask.id]
 *   （[ScheduledTaskRun.taskId] 即该 id；同一 Task 的多个 Run 去重为一个键）。
 *
 * 顺序稳定：活跃优先、其后按源插入序（沿用 [DeviceTaskProjection.snapshot] 语义）。
 */
internal object DeviceTaskProjectionSources {

    const val SOURCE_TYPE_CHAT = "chat"
    const val SOURCE_TYPE_SCHEDULED_TASK = "scheduled_task"

    /**
     * run 级事实源记录的最小形状（活跃 run 与归档/结果记录共用）。
     * [handoffPayload] 为 EntryHandoff.payload 原文；null/空白表示无 payload。
     */
    data class RunRecord(
        val runId: String,
        val conversationId: String,
        val handoffPayload: String? = null,
    )

    /** Chat Task 键（a/c 共用回退规则，见类文档）。 */
    fun chatTaskKey(record: RunRecord): DeviceTaskKey {
        val payload = record.handoffPayload?.takeIf(String::isNotBlank)
        val sourceTaskId = when {
            payload == null -> ChatTaskId.legacyFallback(record.conversationId, record.runId)
            payload.startsWith("{") -> {
                // 只有 agent_ui payload 可整体交给 codec；其他/损坏 JSON 一律按稳定锚点回退，
                // 禁止把 payload 原文（可能含用户指令）拼进键。
                val json = runCatching { JSONObject(payload) }.getOrNull()
                when {
                    json == null ->
                        ChatTaskId.legacyFallback(record.conversationId.ifBlank { record.runId }, record.runId)
                    json.optString("type") == AgentUiHandoffPayload.TYPE ->
                        AgentUiHandoffPayload.from(payload).taskIdOrFallback(record.runId)
                    else -> {
                        val anchor = json.optString("conversationKey")
                            .ifBlank { record.conversationId }
                            .ifBlank { record.runId }
                        ChatTaskId.legacyFallback(anchor, record.runId)
                    }
                }
            }
            else -> AgentUiHandoffPayload.from(payload).taskIdOrFallback(record.runId)
        }
        return DeviceTaskKey(SOURCE_TYPE_CHAT, sourceTaskId)
    }

    /** a. 活跃 chat run 键来源（runId + conversationId + 可解析的 EntryHandoff payload）。 */
    fun activeChatTaskKeys(activeRuns: () -> List<RunRecord>): () -> List<DeviceTaskKey> =
        chatKeysOf(activeRuns)

    /** c. 归档/结果记录键来源（AgentRunArchiveStore 归档、AgentRuntimeResultStore 未 ACK 结果）。 */
    fun archivedRunTaskKeys(archivedRuns: () -> List<RunRecord>): () -> List<DeviceTaskKey> =
        chatKeysOf(archivedRuns)

    /** b. scheduled run 键来源：sourceTaskId = [ScheduledTaskRun.taskId]（即 [ScheduledTask.id]）。 */
    fun scheduledRunKeys(scheduledRuns: () -> List<ScheduledTaskRun>): () -> List<DeviceTaskKey> =
        { scheduledRuns().map { scheduledTaskKey(it.taskId) }.distinctKeys() }

    /** b. 直接持有 [ScheduledTask] 列表时的键来源。 */
    fun scheduledTaskKeys(scheduledTasks: () -> List<ScheduledTask>): () -> List<DeviceTaskKey> =
        { scheduledTasks().map { scheduledTaskKey(it.id) }.distinctKeys() }

    /** scheduled Task 键（[ScheduledTask.id]）。 */
    fun scheduledTaskKey(taskId: String): DeviceTaskKey =
        DeviceTaskKey(SOURCE_TYPE_SCHEDULED_TASK, taskId)

    /**
     * 装配：三类事实源接入 [DeviceTaskProjection]。
     * 快照顺序 = 活跃 chat run → scheduled run → 归档/结果记录；同一 Task 多 Run 去重为一个键。
     */
    fun assemble(
        activeRuns: () -> List<RunRecord> = { emptyList() },
        scheduledRuns: () -> List<ScheduledTaskRun> = { emptyList() },
        archivedRuns: () -> List<RunRecord> = { emptyList() },
    ): DeviceTaskProjection {
        val activeKeys = activeChatTaskKeys(activeRuns)
        val scheduledKeys = scheduledRunKeys(scheduledRuns)
        val archivedKeys = archivedRunTaskKeys(archivedRuns)
        return DeviceTaskProjection(
            activeTaskKeys = activeKeys,
            rootTaskKeys = { scheduledKeys() + archivedKeys() },
        )
    }

    private fun chatKeysOf(records: () -> List<RunRecord>): () -> List<DeviceTaskKey> =
        { records().map(::chatTaskKey).distinctKeys() }

    /** 去重（同一 Task 多 Run 只留一个键），保持首次出现顺序。 */
    private fun List<DeviceTaskKey>.distinctKeys(): List<DeviceTaskKey> {
        val seen = LinkedHashSet<DeviceTaskKey>()
        seen += this
        return seen.toList()
    }
}
