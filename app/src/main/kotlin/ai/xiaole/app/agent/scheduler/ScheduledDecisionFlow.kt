package ai.xiaole.app.agent.scheduler

import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskUnattendedPolicy

/**
 * 调度侧 Decision 流转契约（design_draft §5.1.1/§5.2 R30）。
 *
 * 纯逻辑：状态写入与 DB 持久化由 ScheduledTaskRepository / ScheduledTaskRunner 执行；
 * 本层只回答"这次触发该怎么走"，便于逐条钉住：
 * - 决策出现 → 无人值守策略分流（等待并提醒 / 跳过本次）；
 * - 用户裁决 → 同一 runId 续行或终止（§5.2 迁移表）；
 * - checkpoint 丢失 → 结果未知，不猜测续行；
 * - 待决/未知期间禁止重复派发本次触发。
 */
internal object ScheduledDecisionFlow {

    enum class RequestedDecisionAction { AwaitDecision, SkipOccurrence }
    enum class ResolvedDecisionAction { ContinueSameRun, EndRun }
    enum class RecoveryAction { MarkUnknownResult }
    enum class ReconcileDisposition { Keep, MarkDanglingFailed, LeaveTerminal }

    /** 决策出现时按无人值守策略分流。 */
    fun onDecisionRequested(policy: ScheduledTaskUnattendedPolicy): RequestedDecisionAction = when (policy) {
        ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND -> RequestedDecisionAction.AwaitDecision
        ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE -> RequestedDecisionAction.SkipOccurrence
    }

    /** 跳过本次触发的目标状态。 */
    fun skipStatus(): ScheduledTaskRunStatus = ScheduledTaskRunStatus.SKIPPED

    /** 触发记录文案（§5.2：写"本次已跳过"）。 */
    fun skipSummary(): String = "本次已跳过"

    /** 用户裁决 → 同一 runId 续行或终止。 */
    fun onDecisionResolved(outcome: DecisionOutcome, onReject: OnReject): ResolvedDecisionAction = when {
        outcome == DecisionOutcome.ALLOW -> ResolvedDecisionAction.ContinueSameRun
        onReject == OnReject.SKIP_ACTION -> ResolvedDecisionAction.ContinueSameRun
        else -> ResolvedDecisionAction.EndRun
    }

    /** 拒绝·不执行并结束本次运行的终态（§5.2 迁移表：→ 已取消）。 */
    fun endRunStatus(): ScheduledTaskRunStatus = ScheduledTaskRunStatus.CANCELLED

    /** checkpoint 丢失/损坏：不猜测续行，转人工处理（R30）。 */
    fun onCheckpointMissing(): RecoveryAction = RecoveryAction.MarkUnknownResult

    /** 结果未知的目标状态。 */
    fun unknownResultStatus(): ScheduledTaskRunStatus = ScheduledTaskRunStatus.UNKNOWN_RESULT

    /** 待决/未知期间禁止重复派发本次触发。 */
    fun blocksDuplicateDispatch(status: ScheduledTaskRunStatus): Boolean = when (status) {
        ScheduledTaskRunStatus.WAITING_FOR_DECISION,
        ScheduledTaskRunStatus.UNKNOWN_RESULT,
        -> true
        else -> false
    }

    /** 回前台/重启对账：决策态保留，悬挂 RUNNING 标失败，终态不动。 */
    fun reconcileDisposition(status: ScheduledTaskRunStatus): ReconcileDisposition = when {
        blocksDuplicateDispatch(status) -> ReconcileDisposition.Keep
        status == ScheduledTaskRunStatus.RUNNING -> ReconcileDisposition.MarkDanglingFailed
        status.isTerminal -> ReconcileDisposition.LeaveTerminal
        else -> ReconcileDisposition.Keep
    }

    // ── 运行记录变换（纯）：同一 runId；pendingDecisionId 只存引用 ─────────

    /** 进入待确认：保留 run 身份，挂 Decision 引用，不设 finishedAt。 */
    fun markWaiting(run: ScheduledTaskRun, decisionId: String): ScheduledTaskRun =
        run.copy(status = ScheduledTaskRunStatus.WAITING_FOR_DECISION, pendingDecisionId = decisionId)

    /** 用户裁决后：同一 runId 续行（清引用）或终止（已取消，清引用）。 */
    fun applyResolution(
        run: ScheduledTaskRun,
        action: ResolvedDecisionAction,
        nowMs: Long,
    ): ScheduledTaskRun = when (action) {
        ResolvedDecisionAction.ContinueSameRun ->
            run.copy(status = ScheduledTaskRunStatus.RUNNING, pendingDecisionId = null)
        ResolvedDecisionAction.EndRun ->
            run.copy(status = endRunStatus(), finishedAt = nowMs, pendingDecisionId = null)
    }

    /** checkpoint 丢失：转结果未知，保留 Decision 引用供审计/人工处理。 */
    fun markUnknown(run: ScheduledTaskRun, nowMs: Long): ScheduledTaskRun =
        run.copy(status = unknownResultStatus(), finishedAt = null, pendingDecisionId = run.pendingDecisionId)
}
