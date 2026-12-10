package ai.xiaole.app.agent.runtime.decision

import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * P1 拒绝理由（纯 JVM）：归一化规则统一；理由随首次裁决写入事件流，重复裁决不覆盖。
 */
class DecisionReasonTest {

    private val decision = PendingDecision(
        decisionId = "dec-1",
        taskId = "sched:task-1",
        runId = "sched-1",
        nodeId = "node-2",
        actionScope = "向联系人 A 发送消息",
        onReject = OnReject.SKIP_ACTION,
    )

    @Test
    fun normalize_trimsWhitespace() {
        assertEquals("不要发给 A", normalizeDecisionReason("  不要发给 A \n"))
    }

    @Test
    fun normalize_blankOrNullBecomesNull() {
        assertNull(normalizeDecisionReason(null))
        assertNull(normalizeDecisionReason(""))
        assertNull(normalizeDecisionReason("   \n\t"))
    }

    @Test
    fun resolutionEvent_keepsReason() {
        val resolution = DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 1L, reason = "时间不对")
        val event = AgentRunCheckpointStore.resolutionEventToAppend(
            listOf(AgentEvent.DecisionRequired(decision)),
            resolution,
        )
        assertEquals("时间不对", event?.resolution?.reason)
    }

    @Test
    fun resolutionEvent_duplicateDoesNotOverwriteFirstReason() {
        val first = AgentEvent.DecisionResolved(
            DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 1L, reason = "第一次"),
        )
        val duplicate = AgentRunCheckpointStore.resolutionEventToAppend(
            listOf(AgentEvent.DecisionRequired(decision), first),
            DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 2L, reason = "第二次"),
        )
        assertNull("重复裁决不写入，首次理由保持不变", duplicate)
    }
}
