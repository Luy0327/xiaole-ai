package ai.xiaole.app.ui.components.chat

import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.components.decision.DecisionResolutionUi
import ai.xiaole.app.ui.components.decision.toDecisionUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chat Decision 流投影（同一 Decision 契约 + Runtime Run 事件）：
 * DecisionRequired 追加待确认卡，DecisionResolved 按 decisionId 幂等收敛，
 * 处理完自动带出下一条（逐条，无批量）。
 */
class ChatDecisionReducerTest {

    private fun required(
        id: String,
        runId: String = "run-1",
        onReject: OnReject = OnReject.END_RUN,
    ) = AgentEvent.DecisionRequired(
        PendingDecision(
            decisionId = id,
            taskId = "chat:c:m",
            runId = runId,
            nodeId = "node-$id",
            actionScope = "动作 $id",
            onReject = onReject,
        )
    )

    @Test
    fun `decision required appends inline decision`() {
        val next = emptyList<DecisionUiState>().applyDecisionEvent(required("d1"))

        assertEquals(1, next.size)
        assertEquals("d1", next.single().decisionId)
        assertEquals("动作 d1", next.single().actionDescription)
    }

    @Test
    fun `duplicate decision required is ignored`() {
        val base = emptyList<DecisionUiState>().applyDecisionEvent(required("d1"))
        val next = base.applyDecisionEvent(required("d1"))

        assertEquals(base, next)
        assertEquals(1, next.size)
    }

    @Test
    fun `multiple pending decisions queue sequentially in arrival order`() {
        val next = emptyList<DecisionUiState>()
            .applyDecisionEvent(required("d1"))
            .applyDecisionEvent(required("d2"))
            .applyDecisionEvent(required("d3"))

        assertEquals(listOf("d1", "d2", "d3"), next.map { it.decisionId })
        // 渲染面永远只呈现第一条待确认（逐条处理，无批量）。
        assertEquals("d1", next.firstPending()?.decisionId)
    }

    @Test
    fun `resolution marks the matching decision only`() {
        val base = emptyList<DecisionUiState>()
            .applyDecisionEvent(required("d1"))
            .applyDecisionEvent(required("d2"))
        val next = base.applyDecisionEvent(
            AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.ALLOW, 100L)),
        )

        assertEquals(2, next.size)
        assertEquals(DecisionResolutionUi.ALLOWED, next.first { it.decisionId == "d1" }.resolution)
        assertNull(next.first { it.decisionId == "d2" }.resolution)
        // 处理完自动带出下一条待确认。
        assertEquals("d2", next.firstPending()?.decisionId)
    }

    @Test
    fun `repeated resolution events for the same id stay idempotent`() {
        val base = emptyList<DecisionUiState>().applyDecisionEvent(required("d1"))
        val resolved = AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.ALLOW, 100L))
        val next = base.applyDecisionEvent(resolved).applyDecisionEvent(resolved)

        assertEquals(1, next.size)
        assertEquals(DecisionResolutionUi.ALLOWED, next.single().resolution)
    }

    @Test
    fun `resolution for unknown decision id is a no-op`() {
        val base = emptyList<DecisionUiState>().applyDecisionEvent(required("d1"))
        val next = base.applyDecisionEvent(
            AgentEvent.DecisionResolved(DecisionResolution("ghost", DecisionOutcome.ALLOW, 1L)),
        )

        assertEquals(base, next)
    }

    @Test
    fun `resolution is applied regardless of arrived decision source because contract is shared`() {
        // 恢复/回放路径只有 resolved 事件（required 已在 checkpoint 中）时，
        // 不得伪造一条 required 卡；resolved-only 是 no-op。
        val next = emptyList<DecisionUiState>().applyDecisionEvent(
            AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.REJECT, 1L)),
        )
        assertTrue(next.isEmpty())
    }

    @Test
    fun `replayed required event does not resurrect resolved decision`() {
        val base = emptyList<DecisionUiState>()
            .applyDecisionEvent(required("d1"))
            .applyDecisionEvent(
                AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.ALLOW, 1L)),
            )
        val next = base.applyDecisionEvent(required("d1"))

        assertEquals(DecisionResolutionUi.ALLOWED, next.single().resolution)
    }

    @Test
    fun `rejected skip and end run outcomes are distinct`() {
        val skip = emptyList<DecisionUiState>().applyDecisionEvent(required("d1", onReject = OnReject.SKIP_ACTION))
            .applyDecisionEvent(AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.REJECT, 1L)))
        val end = emptyList<DecisionUiState>().applyDecisionEvent(required("d1", onReject = OnReject.END_RUN))
            .applyDecisionEvent(AgentEvent.DecisionResolved(DecisionResolution("d1", DecisionOutcome.REJECT, 1L)))

        assertEquals(DecisionResolutionUi.SKIPPED, skip.single().resolution)
        assertEquals(DecisionResolutionUi.ENDED_RUN, end.single().resolution)
    }
}

/** DecisionActionGate：同一 decisionId 的裁决动作只派发一次（防连点/重复副作用）。 */
class DecisionActionGateTest {

    @Test
    fun `only first dispatch passes`() {
        val gate = DecisionActionGate()
        assertTrue(gate.tryDispatch("d1"))
        assertFalse(gate.tryDispatch("d1"))
    }

    @Test
    fun `allow and reject share the same idempotency key`() {
        val gate = DecisionActionGate()
        assertTrue(gate.tryDispatch("d1"))
        // 迟到的另一面点击（先允许后拒绝）不得二次派发。
        assertFalse(gate.tryDispatch("d1"))
    }

    @Test
    fun `different decisions dispatch independently`() {
        val gate = DecisionActionGate()
        assertTrue(gate.tryDispatch("d1"))
        assertTrue(gate.tryDispatch("d2"))
    }
}
