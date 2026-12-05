package ai.xiaole.app.agent.runtime.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft §5.1.1 R29/R30：Decision 持久化契约。
 * 最小元数据 = decisionId/taskId/runId/nodeId/动作范围/onReject；
 * resolution 按 decisionId 幂等；Decision event 必须先持久化成功才发布待确认。
 */
class PendingDecisionTest {

    private fun decision(id: String = "dec-1") = PendingDecision(
        decisionId = id,
        taskId = "chat:conv-1:user-1",
        runId = "run-1",
        nodeId = "node-3",
        actionScope = "向联系人 A 发送消息",
        onReject = OnReject.SKIP_ACTION,
    )

    @Test
    fun contract_carriesDocumentedMinimalMetadata() {
        val d = decision()
        assertEquals("dec-1", d.decisionId)
        assertEquals("chat:conv-1:user-1", d.taskId)
        assertEquals("run-1", d.runId)
        assertEquals("node-3", d.nodeId)
        assertEquals("向联系人 A 发送消息", d.actionScope)
        assertEquals(OnReject.SKIP_ACTION, d.onReject)
    }

    @Test
    fun onReject_isExactlyTwoOptions() {
        // §5.1：不执行并结束本次运行 / 跳过此动作并继续，无第三种含糊语义
        assertEquals(setOf(OnReject.END_RUN, OnReject.SKIP_ACTION), OnReject.entries.toSet())
    }

    @Test
    fun resolution_firstWins_duplicatesIgnored() {
        val ledger = DecisionResolutionLedger()
        assertTrue(ledger.resolve(DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 1L)))
        assertFalse("重复裁决必须被忽略", ledger.resolve(DecisionResolution("dec-1", DecisionOutcome.REJECT, resolvedAt = 2L)))
        assertTrue(ledger.isResolved("dec-1"))
    }

    @Test
    fun resolution_decisionsAreIndependent() {
        val ledger = DecisionResolutionLedger()
        assertTrue(ledger.resolve(DecisionResolution("dec-1", DecisionOutcome.ALLOW, resolvedAt = 1L)))
        assertTrue(ledger.resolve(DecisionResolution("dec-2", DecisionOutcome.REJECT, resolvedAt = 2L)))
        assertEquals(DecisionOutcome.ALLOW, ledger.outcomeOf("dec-1"))
        assertEquals(DecisionOutcome.REJECT, ledger.outcomeOf("dec-2"))
    }

    @Test
    fun gate_publishesOnlyAfterPersistSucceeds() {
        val order = mutableListOf<String>()
        val gate = PendingDecisionGate(
            persist = { order.add("persist"); true },
            publish = { order.add("publish") },
        )
        assertTrue(gate.request(decision()))
        assertEquals(listOf("persist", "publish"), order)
    }

    @Test
    fun gate_persistFailure_neverPublishes() {
        var published = false
        val gate = PendingDecisionGate(
            persist = { false },
            publish = { published = true },
        )
        assertFalse(gate.request(decision()))
        assertFalse("持久化失败不得发布待确认", published)
    }
}
