package ai.xiaole.app.agent.runtime

import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft §5.1.1 R27/R28：Chat Task 身份契约。
 * 一条持久化用户消息只对应一个 Chat Task；同消息重跑/编辑提交沿用 Task ID、runId 各自唯一；
 * 新消息（内容相同也算）创建新 Task；旧记录无关联时按 (conversationId, runId) 退化为单 Run Task。
 */
class ChatTaskIdTest {

    @Test
    fun task_isStableForSamePersistedMessage() {
        val a = ChatTaskId.of("conv-1", "user-run-1")
        val b = ChatTaskId.of("conv-1", "user-run-1")
        assertEquals(a, b)
    }

    @Test
    fun task_differsForNewMessage_evenWithIdenticalContent() {
        // 身份由消息 ID 决定，不比较文本（禁止文本相似度归组）
        val first = ChatTaskId.of("conv-1", "user-run-1")
        val second = ChatTaskId.of("conv-1", "user-run-2")
        assertNotEquals(first, second)
    }

    @Test
    fun task_differsAcrossConversations() {
        assertNotEquals(
            ChatTaskId.of("conv-1", "user-1"),
            ChatTaskId.of("conv-2", "user-1"),
        )
    }

    @Test
    fun reruns_reuseTaskId_runsRemainDistinct() {
        // 同一持久化消息的两次执行：Task ID 相同（归组），runId 不同（各为独立 Run）
        val taskId = ChatTaskId.of("conv-1", "user-run-1")
        val run1 = "run-1111"
        val run2 = "run-2222"
        assertNotEquals(run1, run2)
        assertEquals(taskId, ChatTaskId.of("conv-1", "user-run-1"))
    }

    @Test
    fun legacyFallback_isSingleRunPerConversationRunPair() {
        val r1 = ChatTaskId.legacyFallback("conv-1", "run-1111")
        val r2 = ChatTaskId.legacyFallback("conv-1", "run-2222")
        assertEquals(r1, ChatTaskId.legacyFallback("conv-1", "run-1111"))
        assertNotEquals(r1, r2)
    }

    @Test
    fun legacyFallback_doesNotCollideWithMessageTasks() {
        assertNotEquals(
            ChatTaskId.of("conv-1", "run-1111"),
            ChatTaskId.legacyFallback("conv-1", "run-1111"),
        )
    }

    @Test
    fun payload_roundTrip_preservesTaskId() {
        val payload = AgentUiHandoffPayload(conversationId = "conv-1", taskId = ChatTaskId.of("conv-1", "user-9"))
        val decoded = AgentUiHandoffPayload.from(payload.toJson())
        assertEquals("conv-1", decoded.conversationId)
        assertEquals(ChatTaskId.of("conv-1", "user-9"), decoded.taskId)
    }

    @Test
    fun payload_withoutTaskId_decodesEmpty_forLegacyFallback() {
        // 旧版 payload（无 taskId 字段）必须照常可读，taskId 为空 → 调用方按 legacyFallback 归组
        val legacyJson = """
            {"type":"agent_ui_handoff","version":2,"conversationId":"conv-1","supplements":[]}
        """.trimIndent()
        val decoded = AgentUiHandoffPayload.from(legacyJson)
        assertEquals("conv-1", decoded.conversationId)
        assertTrue(decoded.taskId.isEmpty())
        assertEquals(ChatTaskId.legacyFallback("conv-1", "run-old"), decoded.taskIdOrFallback("run-old"))
    }

    @Test
    fun payload_taskIdOrFallback_usesTaskIdWhenPresent() {
        val payload = AgentUiHandoffPayload(conversationId = "conv-1", taskId = ChatTaskId.of("conv-1", "user-9"))
        assertEquals(
            ChatTaskId.of("conv-1", "user-9"),
            payload.taskIdOrFallback("run-anything"),
        )
    }

    @Test
    fun chatRunPayload_withOriginMessageId_getsExplicitTaskId() {
        val payload = AgentUiHandoffPayload.forChatRun("conv-1", "user-42")
        assertEquals(ChatTaskId.of("conv-1", "user-42"), payload.taskId)
    }

    @Test
    fun chatRunPayload_withoutOriginMessageId_leavesTaskIdEmptyForLegacyFallback() {
        val payload = AgentUiHandoffPayload.forChatRun("conv-1", null)
        assertEquals("", payload.taskId)
        assertEquals(ChatTaskId.legacyFallback("conv-1", "run-x"), payload.taskIdOrFallback("run-x"))
    }
}
