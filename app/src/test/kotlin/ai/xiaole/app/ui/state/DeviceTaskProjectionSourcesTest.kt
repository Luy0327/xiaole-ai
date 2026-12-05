package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.ChatTaskId
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskTriggerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * T2.6 统一任务投影接入（design_draft §5.1.1 记录生命周期 / 首批最小实现约束）：
 * 装配层从三类事实源取键——活跃 chat run、scheduled run、归档/结果记录。
 *
 * 不变式：只存 `(sourceType, sourceTaskId)` 关联键；状态一律回源查询，禁止第二份状态源。
 * 键语义：chat → sourceTaskId = ChatTaskId 值（taskIdOrFallback / legacyFallback 回退）；
 * scheduled → sourceTaskId = ScheduledTask.id；同一 Task 多个 Run 去重为一个键；
 * 顺序稳定：活跃优先、其后按源插入序。
 */
class DeviceTaskProjectionSourcesTest {

    private fun chatPayload(conversationId: String, taskId: String): String =
        AgentUiHandoffPayload(conversationId = conversationId, taskId = taskId).toJson()

    // ---------- a/c 共用键回退规则 ----------

    @Test
    fun chatKey_prefersTaskIdFromHandoffPayload() {
        val taskId = ChatTaskId.of("conv-1", "user-9")
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-1",
                conversationId = "conv-1",
                handoffPayload = chatPayload("conv-1", taskId),
            ),
        )
        assertEquals(DeviceTaskKey("chat", taskId), key)
    }

    @Test
    fun chatKey_payloadWithoutTaskId_fallsBackToLegacyPerRun() {
        // 旧 payload（无 taskId 字段）→ 按 (payload.conversationId, runId) 退化为单 Run Task
        val legacyJson = """{"type":"agent_ui_handoff","version":2,"conversationId":"conv-1","supplements":[]}"""
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-old",
                conversationId = "conv-1",
                handoffPayload = legacyJson,
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-1", "run-old")), key)
    }

    @Test
    fun chatKey_legacyPlainStringPayload_treatedAsConversationId() {
        // 最旧 payload 就是裸 conversationId 字符串
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-2",
                conversationId = "conv-a",
                handoffPayload = "conv-a",
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-a", "run-2")), key)
    }

    @Test
    fun chatKey_withoutPayload_fallsBackToRecordConversationId() {
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-3",
                conversationId = "conv-1",
                handoffPayload = null,
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-1", "run-3")), key)
    }

    // ---------- a. 活跃 chat run ----------

    @Test
    fun activeChatTaskKeys_dedupsMultipleRunsOfSameTask() {
        val taskId = ChatTaskId.of("conv-1", "user-9")
        val keys = DeviceTaskProjectionSources.activeChatTaskKeys {
            listOf(
                DeviceTaskProjectionSources.RunRecord("run-1", "conv-1", chatPayload("conv-1", taskId)),
                DeviceTaskProjectionSources.RunRecord("run-2", "conv-1", chatPayload("conv-1", taskId)),
            )
        }.invoke()
        assertEquals(listOf(DeviceTaskKey("chat", taskId)), keys)
    }

    @Test
    fun activeChatTaskKeys_keepsDistinctTasksInInsertionOrder() {
        val keys = DeviceTaskProjectionSources.activeChatTaskKeys {
            listOf(
                DeviceTaskProjectionSources.RunRecord("run-1", "conv-1", chatPayload("conv-1", ChatTaskId.of("conv-1", "user-1"))),
                DeviceTaskProjectionSources.RunRecord("run-2", "conv-2", null),
            )
        }.invoke()
        assertEquals(
            listOf(
                DeviceTaskKey("chat", ChatTaskId.of("conv-1", "user-1")),
                DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-2", "run-2")),
            ),
            keys,
        )
    }

    // ---------- b. scheduled run ----------

    @Test
    fun scheduledRunKeys_useScheduledTaskId_andDedupRunsPerTask() {
        val keys = DeviceTaskProjectionSources.scheduledRunKeys {
            listOf(
                scheduledRun(id = "srun-1", taskId = "st-1"),
                scheduledRun(id = "srun-2", taskId = "st-1"),
                scheduledRun(id = "srun-3", taskId = "st-2"),
            )
        }.invoke()
        assertEquals(
            listOf(
                DeviceTaskKey("scheduled_task", "st-1"),
                DeviceTaskKey("scheduled_task", "st-2"),
            ),
            keys,
        )
    }

    @Test
    fun scheduledTaskKeys_useScheduledTaskId() {
        val keys = DeviceTaskProjectionSources.scheduledTaskKeys {
            listOf(
                ScheduledTask(id = "st-1", name = "a", prompt = "p"),
                ScheduledTask(id = "st-2", name = "b", prompt = "p"),
            )
        }.invoke()
        assertEquals(
            listOf(
                DeviceTaskKey("scheduled_task", "st-1"),
                DeviceTaskKey("scheduled_task", "st-2"),
            ),
            keys,
        )
    }

    // ---------- c. 归档/结果记录 ----------

    @Test
    fun archivedRunTaskKeys_resolveTaskIdSameRuleAsActive() {
        val taskId = ChatTaskId.of("conv-1", "user-9")
        val keys = DeviceTaskProjectionSources.archivedRunTaskKeys {
            listOf(
                DeviceTaskProjectionSources.RunRecord("run-a", "conv-1", chatPayload("conv-1", taskId)),
                DeviceTaskProjectionSources.RunRecord("run-b", "conv-2", null),
            )
        }.invoke()
        assertEquals(
            listOf(
                DeviceTaskKey("chat", taskId),
                DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-2", "run-b")),
            ),
            keys,
        )
    }

    // ---------- 装配进 DeviceTaskProjection ----------

    @Test
    fun assemble_snapshot_activeFirstThenScheduledThenArchived_deduped() {
        val taskId = ChatTaskId.of("conv-1", "user-9")
        val projection = DeviceTaskProjectionSources.assemble(
            activeRuns = {
                listOf(
                    DeviceTaskProjectionSources.RunRecord("run-1", "conv-1", chatPayload("conv-1", taskId)),
                    DeviceTaskProjectionSources.RunRecord("run-2", "conv-2", null),
                )
            },
            scheduledRuns = {
                listOf(
                    scheduledRun(id = "srun-1", taskId = "st-1"),
                    scheduledRun(id = "srun-2", taskId = "st-1"),
                )
            },
            archivedRuns = {
                listOf(
                    // 与活跃 run 同一 Task（重跑先后两 Run）→ 只保留活跃位次的键
                    DeviceTaskProjectionSources.RunRecord("run-0", "conv-1", chatPayload("conv-1", taskId)),
                    DeviceTaskProjectionSources.RunRecord("run-3", "conv-3", null),
                )
            },
        )
        assertEquals(
            listOf(
                DeviceTaskKey("chat", taskId),
                DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-2", "run-2")),
                DeviceTaskKey("scheduled_task", "st-1"),
                DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-3", "run-3")),
            ),
            projection.snapshot(),
        )
    }

    @Test
    fun assemble_keysOfRoutesBySourceType() {
        val projection = DeviceTaskProjectionSources.assemble(
            activeRuns = {
                listOf(DeviceTaskProjectionSources.RunRecord("run-1", "conv-1", null))
            },
            scheduledRuns = {
                listOf(scheduledRun(id = "srun-1", taskId = "st-1"))
            },
        )
        assertEquals(
            listOf(DeviceTaskKey("scheduled_task", "st-1")),
            projection.keysOf("scheduled_task"),
        )
        assertEquals(
            listOf(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-1", "run-1"))),
            projection.keysOf("chat"),
        )
    }

    @Test
    fun assemble_defaultSourcesYieldEmptySnapshot() {
        assertEquals(emptyList<DeviceTaskKey>(), DeviceTaskProjectionSources.assemble().snapshot())
    }

    // ---------- 集成修复：回退键禁止携带 payload 原文（隐私） ----------

    @Test
    fun chatKey_externalArchivePayload_usesConversationKeyAndNeverRawPayload() {
        val secret = "秘密指令：查询明天的日程"
        val payload = """{"type":"agent_external_archive","conversationKey":"ck-1","userText":"$secret"}"""
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-9",
                conversationId = "",
                handoffPayload = payload,
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("ck-1", "run-9")), key)
        assertFalse("payload 原文不得进入键", key.sourceTaskId.contains(secret))
    }

    @Test
    fun chatKey_externalArchiveWithoutConversationKey_fallsBackToRecordConversationId() {
        val payload = """{"type":"agent_external_archive","userText":"secret text"}"""
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-9",
                conversationId = "conv-7",
                handoffPayload = payload,
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-7", "run-9")), key)
        assertFalse(key.sourceTaskId.contains("secret text"))
    }

    @Test
    fun chatKey_corruptJsonPayload_neverLeaksRawPayload() {
        val corrupt = "{corrupt-json-with-private-text"
        val key = DeviceTaskProjectionSources.chatTaskKey(
            DeviceTaskProjectionSources.RunRecord(
                runId = "run-9",
                conversationId = "conv-7",
                handoffPayload = corrupt,
            ),
        )
        assertEquals(DeviceTaskKey("chat", ChatTaskId.legacyFallback("conv-7", "run-9")), key)
        assertFalse(key.sourceTaskId.contains("private"))
    }

    private fun scheduledRun(id: String, taskId: String): ScheduledTaskRun =
        ScheduledTaskRun(
            id = id,
            taskId = taskId,
            triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
            scheduledForAt = 0L,
            startedAt = 0L,
            status = ScheduledTaskRunStatus.DELIVERED,
        )
}
