package ai.xiaole.app.agent.runtime.ipc

import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * design_draft §5.1.1 R30：Decision/Resolution 事件必须经既有事件通道可持久化、可恢复
 * （checkpoint 写入与重放走 AgentEventJsonCodec）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentEventDecisionCodecTest {

    private val pending = PendingDecision(
        decisionId = "dec-1",
        taskId = "chat:conv-1:user-1",
        runId = "run-1",
        nodeId = "node-3",
        actionScope = "向联系人 A 发送消息",
        onReject = OnReject.SKIP_ACTION,
    )

    @Test
    fun decisionRequired_roundTripsThroughEventJsonCodec() {
        val decoded = AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(AgentEvent.DecisionRequired(pending)))
        assertEquals(AgentEvent.DecisionRequired(pending), decoded)
    }

    @Test
    fun decisionResolved_roundTripsThroughEventJsonCodec() {
        val event = AgentEvent.DecisionResolved(DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 123L))
        assertEquals(event, AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(event)))
    }

    @Test
    fun decisionResolved_withReason_roundTrips() {
        val event = AgentEvent.DecisionResolved(
            DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 5L, reason = "换个联系人"),
        )
        assertEquals(event, AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(event)))
    }

    @Test
    fun decisionResolved_blankReason_decodesAsNull() {
        val event = AgentEvent.DecisionResolved(
            DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 5L, reason = "   "),
        )
        val decoded = AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(event)) as AgentEvent.DecisionResolved
        assertEquals(null, decoded.resolution.reason)
    }

    @Test
    fun decisionEvents_surviveRecoveryProjection() {
        // decode() 会施加 recoveryProjection()；恢复路径不得丢弃待决决策与其裁决
        assertNotNull(AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(AgentEvent.DecisionRequired(pending))))
        assertNotNull(AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(AgentEvent.DecisionResolved(DecisionResolution("dec-1", DecisionOutcome.REJECT, 1L)))))
    }
}
