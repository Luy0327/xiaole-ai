package ai.xiaole.app.ui.components.decision

import android.content.Context
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.normalizeDecisionReason
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.scheduler.ScheduledDecisionFlow
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ScheduledDecisionResult { OK, WRITE_FAILED, RESUME_UNAVAILABLE }

/**
 * 非聊天来源（计划任务 / 外部交接）的决策裁决：决策面板与任务详情内联卡共用同一条落盘路径。
 * 首次裁决才会被接受（R30 幂等台账）；执行端已不在时按副作用未知处理，不显示“运行中”。
 */
internal suspend fun resolveScheduledDecision(
    context: Context,
    decision: DecisionUiState,
    outcome: DecisionOutcome,
    conversationId: String?,
    reason: String? = null,
): ScheduledDecisionResult = withContext(Dispatchers.IO) {
    val onReject = when (decision.onReject) {
        DecisionOnRejectUi.END_RUN -> OnReject.END_RUN
        DecisionOnRejectUi.SKIP_ACTION -> OnReject.SKIP_ACTION
    }
    val persisted = AgentRunCheckpointStore.resolvePendingDecision(
        context = context,
        runId = decision.runId,
        resolution = DecisionResolution(
            decisionId = decision.decisionId,
            outcome = outcome,
            resolvedAt = System.currentTimeMillis(),
            reason = normalizeDecisionReason(reason),
        ),
    )
    if (!persisted) return@withContext ScheduledDecisionResult.WRITE_FAILED
    val stillExecuting = if (conversationId == null) {
        ScheduledTaskRepository.applyDecisionResolution(
            runId = decision.runId,
            action = ScheduledDecisionFlow.onDecisionResolved(outcome, onReject),
            context = context,
        )
        val active = AgentRuntimeClient(context, AndroidAgentLogger).queryActiveRuns()
        val executing = active is AgentRuntimeClient.ActiveRunsQuery.Known && decision.runId in active.runIds
        if (!executing) {
            ScheduledTaskRepository.markRunUnknownResult(runId = decision.runId, context = context)
        }
        executing
    } else {
        true
    }
    PendingDecisionNotificationCenter.resolve(context, decision.decisionId)
    if (stillExecuting) ScheduledDecisionResult.OK else ScheduledDecisionResult.RESUME_UNAVAILABLE
}
