package ai.xiaole.app.ui.model

import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.data.model.ScheduledTaskRunStatus

internal sealed interface TaskDetailUiState {
    data object Loading : TaskDetailUiState

    data class Ready(val detail: TaskDetailUi) : TaskDetailUiState

    data object Missing : TaskDetailUiState

    data object Unavailable : TaskDetailUiState
}

internal data class TaskDetailUi(
    val sourceType: String,
    val sourceTaskId: String,
    val runId: String,
    val title: String,
    val status: ScheduledTaskRunStatus?,
    val createdAt: Long,
    val summary: String,
    val conversationId: String? = null,
    val archiveSource: String? = null,
    val progressPercent: Int? = null,
    val completedSteps: Int? = null,
    val acknowledgeRuntimeResult: Boolean = false,
    val pendingDecision: TaskDetailDecision? = null,
    val timeline: List<TaskDetailTimelineEntry> = emptyList(),
    val receipts: List<TaskDetailReceipt> = emptyList(),
)

internal data class TaskDetailDecision(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val actionScope: String,
    val onReject: OnReject,
    val conversationId: String? = null,
)

internal data class TaskDetailReceipt(
    val id: String,
    val runId: String,
    val taskId: String,
    val decisionId: String?,
    val toolName: String,
    val domain: AutonomyDomain,
    val risk: ActionRisk,
    val reversible: Boolean,
    val target: String?,
    val summary: String,
    val createdAt: Long,
)

internal data class TaskDetailTimelineEntry(
    val runId: String,
    val status: ScheduledTaskRunStatus?,
    val createdAt: Long,
    val summary: String,
)
