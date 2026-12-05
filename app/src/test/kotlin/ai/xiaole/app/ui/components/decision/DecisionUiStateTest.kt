package ai.xiaole.app.ui.components.decision

import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R23 Decision 视图契约映射：Runtime 事实源字段到共享 UI 投影，缺失字段不编造。 */
class DecisionUiStateTest {

    private fun decision(onReject: OnReject) = PendingDecision(
        decisionId = "dec-1",
        taskId = "chat:c1:m1",
        runId = "run-1",
        nodeId = "node-1",
        actionScope = "向联系人 A 发送消息",
        onReject = onReject,
    )

    @Test
    fun `maps runtime pending decision to shared view contract`() {
        val view = decision(OnReject.SKIP_ACTION).toDecisionUiState()

        assertEquals("dec-1", view.decisionId)
        assertEquals("chat:c1:m1", view.taskId)
        assertEquals("run-1", view.runId)
        assertEquals("node-1", view.nodeId)
        assertEquals("向联系人 A 发送消息", view.actionDescription)
        assertEquals(DecisionOnRejectUi.SKIP_ACTION, view.onReject)
    }

    @Test
    fun `unavailable contract fields stay null instead of being fabricated`() {
        val view = decision(OnReject.END_RUN).toDecisionUiState()

        assertNull(view.riskLevel)
        assertNull(view.reversible)
        assertNull(view.compensationAdvice)
        assertNull(view.impactScope)
        assertNull(view.evidenceReference)
        assertTrue(view.alternatives.isEmpty())
    }

    @Test
    fun `onReject mapping is exhaustive and preserves semantics`() {
        assertEquals(DecisionOnRejectUi.END_RUN, OnReject.END_RUN.toDecisionOnRejectUi())
        assertEquals(DecisionOnRejectUi.SKIP_ACTION, OnReject.SKIP_ACTION.toDecisionOnRejectUi())
    }

    @Test
    fun `reject label resolves strictly by onReject`() {
        assertEquals(
            DecisionRejectLabel.END_RUN,
            DecisionOnRejectUi.END_RUN.rejectLabel(),
        )
        assertEquals(
            DecisionRejectLabel.SKIP_ACTION,
            DecisionOnRejectUi.SKIP_ACTION.rejectLabel(),
        )
    }

    @Test
    fun `payment and high risk irreversible actions never offer automatic approval`() {
        val payment = DecisionUiState(
            decisionId = "d",
            taskId = "t",
            runId = "r",
            nodeId = "n",
            actionDescription = "支付订单",
            onReject = DecisionOnRejectUi.END_RUN,
            riskLevel = DecisionRiskLevelUi.HIGH,
            reversible = false,
            involvesPayment = true,
        )
        val irreversible = DecisionUiState(
            decisionId = "d",
            taskId = "t",
            runId = "r",
            nodeId = "n",
            actionDescription = "删除数据",
            onReject = DecisionOnRejectUi.END_RUN,
            riskLevel = DecisionRiskLevelUi.HIGH,
            reversible = false,
        )
        val reversible = irreversible.copy(reversible = true)

        assertFalse(payment.canOfferAutoRule)
        assertFalse(irreversible.canOfferAutoRule)
        // 支付与高风险不可逆永远逐次确认：允许一次也不改变域规则。
        assertFalse(payment.allowsOneClickBatch)
        assertFalse(irreversible.allowsOneClickBatch)
        assertTrue(reversible.canOfferAutoRule)
    }

    @Test
    fun `resolve outcome marks view resolved`() {
        val view = decision(OnReject.SKIP_ACTION).toDecisionUiState()
        val allowed = view.resolved(DecisionResolutionUi.ALLOWED)
        val skipped = view.resolved(DecisionResolutionUi.SKIPPED)
        val ended = view.resolved(DecisionResolutionUi.ENDED_RUN)

        assertEquals(DecisionResolutionUi.ALLOWED, allowed.resolution)
        assertEquals(DecisionResolutionUi.SKIPPED, skipped.resolution)
        assertEquals(DecisionResolutionUi.ENDED_RUN, ended.resolution)
    }
}
