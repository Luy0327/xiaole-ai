package ai.xiaole.app.agent.scheduler

import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskUnattendedPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft §5.1.1/§5.2 R30 调度侧契约：
 * 无人值守策略决定 occurrence 去向；裁决映射到同一 runId 的续行/终止；
 * checkpoint 丢失转结果未知且禁止重复派发；待决/未知期间不重复派发本次触发。
 */
class ScheduledDecisionFlowTest {

    // ── 决策出现：按无人值守策略分流 ──────────────────────────────────────

    @Test
    fun decisionRequested_waitAndRemind_marksWaitingForDecision() {
        val action = ScheduledDecisionFlow.onDecisionRequested(ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        assertEquals(ScheduledDecisionFlow.RequestedDecisionAction.AwaitDecision, action)
    }

    @Test
    fun decisionRequested_skipOccurrence_skipsWithDocumentedSummary() {
        val action = ScheduledDecisionFlow.onDecisionRequested(ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE)
        assertEquals(ScheduledDecisionFlow.RequestedDecisionAction.SkipOccurrence, action)
        assertEquals(ScheduledTaskRunStatus.SKIPPED, ScheduledDecisionFlow.skipStatus())
        assertTrue(ScheduledDecisionFlow.skipSummary().contains("本次已跳过"))
    }

    // ── 裁决映射：同一 runId 续行或终止（§5.2 迁移表） ────────────────────

    @Test
    fun resolved_allow_continuesSameRun() {
        val action = ScheduledDecisionFlow.onDecisionResolved(DecisionOutcome.ALLOW, OnReject.SKIP_ACTION)
        assertEquals(ScheduledDecisionFlow.ResolvedDecisionAction.ContinueSameRun, action)
    }

    @Test
    fun resolved_rejectEndRun_endsRunAsCancelled() {
        val action = ScheduledDecisionFlow.onDecisionResolved(DecisionOutcome.REJECT, OnReject.END_RUN)
        assertEquals(ScheduledDecisionFlow.ResolvedDecisionAction.EndRun, action)
        assertEquals(ScheduledTaskRunStatus.CANCELLED, ScheduledDecisionFlow.endRunStatus())
    }

    @Test
    fun resolved_rejectSkipAction_continuesSameRun() {
        val action = ScheduledDecisionFlow.onDecisionResolved(DecisionOutcome.REJECT, OnReject.SKIP_ACTION)
        assertEquals(ScheduledDecisionFlow.ResolvedDecisionAction.ContinueSameRun, action)
    }

    // ── checkpoint 丢失：不猜测续行（R30） ────────────────────────────────

    @Test
    fun checkpointMissing_marksUnknownResult() {
        val action = ScheduledDecisionFlow.onCheckpointMissing()
        assertEquals(ScheduledDecisionFlow.RecoveryAction.MarkUnknownResult, action)
        assertEquals(ScheduledTaskRunStatus.UNKNOWN_RESULT, ScheduledDecisionFlow.unknownResultStatus())
    }

    // ── 防重复派发与对账处置 ──────────────────────────────────────────────

    @Test
    fun waitingAndUnknownBlockDuplicateDispatch() {
        assertTrue(ScheduledDecisionFlow.blocksDuplicateDispatch(ScheduledTaskRunStatus.WAITING_FOR_DECISION))
        assertTrue(ScheduledDecisionFlow.blocksDuplicateDispatch(ScheduledTaskRunStatus.UNKNOWN_RESULT))
        assertFalse(ScheduledDecisionFlow.blocksDuplicateDispatch(ScheduledTaskRunStatus.RUNNING))
        assertFalse(ScheduledDecisionFlow.blocksDuplicateDispatch(ScheduledTaskRunStatus.DELIVERED))
        assertFalse(ScheduledDecisionFlow.blocksDuplicateDispatch(ScheduledTaskRunStatus.SKIPPED))
    }

    @Test
    fun reconcile_keepsDecisionStates_butStillFailsDanglingRunning() {
        // 对账不得把待决/未知当"悬挂运行"误杀，也不得复活终态
        assertEquals(ScheduledDecisionFlow.ReconcileDisposition.Keep, ScheduledDecisionFlow.reconcileDisposition(ScheduledTaskRunStatus.WAITING_FOR_DECISION))
        assertEquals(ScheduledDecisionFlow.ReconcileDisposition.Keep, ScheduledDecisionFlow.reconcileDisposition(ScheduledTaskRunStatus.UNKNOWN_RESULT))
        assertEquals(ScheduledDecisionFlow.ReconcileDisposition.MarkDanglingFailed, ScheduledDecisionFlow.reconcileDisposition(ScheduledTaskRunStatus.RUNNING))
        assertEquals(ScheduledDecisionFlow.ReconcileDisposition.LeaveTerminal, ScheduledDecisionFlow.reconcileDisposition(ScheduledTaskRunStatus.DELIVERED))
    }

    @Test
    fun decisionStates_areNotTerminal() {
        // §5.2：结果未知/待确认不是终态，必须经用户处理退出
        assertFalse(ScheduledTaskRunStatus.WAITING_FOR_DECISION.isTerminal)
        assertFalse(ScheduledTaskRunStatus.UNKNOWN_RESULT.isTerminal)
        assertFalse(ScheduledTaskRunStatus.WAITING_FOR_DECISION.countsAsFailure)
        assertFalse(ScheduledTaskRunStatus.UNKNOWN_RESULT.countsAsFailure)
    }

    // ── 运行记录变换：同一 runId，引用只存不复制 ──────────────────────────

    private fun waitingRun() = ai.xiaole.app.data.model.ScheduledTaskRun(
        id = "sched-run-1",
        taskId = "task-1",
        triggerSource = ai.xiaole.app.data.model.ScheduledTaskTriggerSource.SCHEDULE,
        scheduledForAt = 1000L,
        startedAt = 1000L,
        status = ScheduledTaskRunStatus.RUNNING,
    )

    @Test
    fun markWaiting_keepsRunIdentity_andCarriesDecisionReferenceOnly() {
        val waiting = ScheduledDecisionFlow.markWaiting(waitingRun(), "dec-1")
        assertEquals("sched-run-1", waiting.id)
        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, waiting.status)
        assertEquals("dec-1", waiting.pendingDecisionId)
        assertNull(waiting.finishedAt)
    }

    @Test
    fun applyResolution_continueSameRun_resumesSameRunIdAndClearsReference() {
        val resumed = ScheduledDecisionFlow.applyResolution(
            ScheduledDecisionFlow.markWaiting(waitingRun(), "dec-1"),
            ScheduledDecisionFlow.ResolvedDecisionAction.ContinueSameRun,
            nowMs = 2000L,
        )
        assertEquals("sched-run-1", resumed.id)
        assertEquals(ScheduledTaskRunStatus.RUNNING, resumed.status)
        assertNull(resumed.pendingDecisionId)
    }

    @Test
    fun applyResolution_endRun_cancelsAndClearsReference() {
        val ended = ScheduledDecisionFlow.applyResolution(
            ScheduledDecisionFlow.markWaiting(waitingRun(), "dec-1"),
            ScheduledDecisionFlow.ResolvedDecisionAction.EndRun,
            nowMs = 2000L,
        )
        assertEquals(ScheduledTaskRunStatus.CANCELLED, ended.status)
        assertEquals(2000L, ended.finishedAt)
        assertNull(ended.pendingDecisionId)
    }

    @Test
    fun markUnknown_keepsDecisionReferenceForAudit_andBlocksDispatch() {
        val unknown = ScheduledDecisionFlow.markUnknown(
            ScheduledDecisionFlow.markWaiting(waitingRun(), "dec-1"),
            nowMs = 2000L,
        )
        assertEquals(ScheduledTaskRunStatus.UNKNOWN_RESULT, unknown.status)
        assertEquals("dec-1", unknown.pendingDecisionId)
        assertTrue(ScheduledDecisionFlow.blocksDuplicateDispatch(unknown.status))
    }
}
