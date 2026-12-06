package ai.xiaole.app.ui.state

import android.content.Context
import ai.xiaole.app.agent.runtime.AgentExecutionService
import ai.xiaole.app.agent.runtime.PendingDecisionNotice
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.AgentRuntimeResultStore
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.autonomy.AutonomyPolicy
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import ai.xiaole.app.ui.model.AgentHomeDashboardUiState
import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi
import ai.xiaole.app.ui.model.HomeRunStatus
import ai.xiaole.app.ui.model.HomeRunUi
import ai.xiaole.app.ui.model.HomeShortcutUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** P10 的一次事实快照；只组合 Runtime、Scheduler 与未 ACK 结果，不拥有执行状态。 */
internal data class HomeDashboardFacts(
    val activeRuns: List<AgentRuntimeWire.ActiveRunSnapshot> = emptyList(),
    val scheduledRuns: Map<String, ScheduledTaskRun> = emptyMap(),
    val scheduledTasks: Map<String, ScheduledTask> = emptyMap(),
    val decisions: List<HomeDecisionUi> = emptyList(),
    val completions: List<AgentRuntimeWire.CompletedRun> = emptyList(),
    val notificationDismissed: Boolean = false,
) {
    fun uiState(
        policy: AutonomyPolicy,
        shortcuts: List<HomeShortcutUi>,
        titleForRun: (String) -> String?,
        isStopRequested: (String) -> Boolean,
        notificationUnavailable: Boolean,
        notificationActionAvailable: Boolean,
    ): AgentHomeDashboardUiState {
        val pendingRunIds = decisions.mapTo(mutableSetOf(), HomeDecisionUi::runId)
        val activeRunIds = activeRuns.mapTo(mutableSetOf(), AgentRuntimeWire.ActiveRunSnapshot::runId)
        val running = activeRuns.map { snapshot ->
            val scheduled = scheduledRuns[snapshot.runId]
            HomeDashboardProjection.activeRun(
                snapshot = snapshot,
                stopping = isStopRequested(snapshot.runId),
                pendingDecision = snapshot.runId in pendingRunIds,
                title = scheduledTasks[scheduled?.taskId]?.name
                    ?: titleForRun(snapshot.runId),
                currentStep = null,
                completedSteps = null,
            )
        }
        val attention = scheduledRuns.values
            .filter { it.id !in activeRunIds && it.status in ATTENTION_STATUSES }
            .map { run ->
                HomeRunUi(
                    runId = run.id,
                    title = scheduledTasks[run.taskId]?.name.orEmpty(),
                    status = run.status.toHomeStatus(),
                    currentStep = null,
                    completedSteps = null,
                    stopping = isStopRequested(run.id),
                )
            }
        val runs = running + attention
        val completionUi = completions.map { completed ->
            val runId = completed.result.runId.ifBlank { completed.handoff.id }
            val external = AgentExternalArchivePayload.from(completed.handoff.payload)
            val chat = AgentUiHandoffPayload.from(completed.handoff.payload)
            HomeCompletionUi(
                runId = runId,
                title = external?.title?.takeIf(String::isNotBlank)
                    ?: titleForRun(runId)
                    ?: chat.conversationId,
                summary = completed.result.content.ifBlank { completed.result.error.orEmpty() },
                completedAtEpochMs = completed.createdAt,
                unread = true,
            )
        }
        val displayDecisions = decisions.map { decision ->
            if (decision.sourceLabel == TaskInboxSource.CHAT.sourceType) {
                decision.copy(taskTitle = titleForRun(decision.runId).orEmpty())
            } else {
                decision
            }
        }
        return AgentHomeDashboardUiState(
            presence = HomeDashboardProjection.presence(runs.size, decisions.size),
            autonomy = HomeDashboardProjection.autonomy(policy),
            decisionQueue = displayDecisions,
            aggregate = HomeDashboardProjection.aggregate(runs, decisions.size),
            unreadCompletions = HomeDashboardProjection.unreadCompletions(completionUi),
            shortcuts = shortcuts,
            notificationUnavailable = (notificationUnavailable || notificationDismissed) && runs.isNotEmpty(),
            notificationActionAvailable = notificationActionAvailable,
            notificationDismissed = notificationDismissed && runs.isNotEmpty(),
        )
    }

    companion object {
        suspend fun load(context: Context, tasks: List<ScheduledTask>): HomeDashboardFacts =
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val active = when (
                    val query = AgentRuntimeClient(appContext, AndroidAgentLogger).queryActiveRuns()
                ) {
                    is AgentRuntimeClient.ActiveRunsQuery.Known -> query.runs
                    AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
                }
                val latestRuns = tasks.mapNotNull { task ->
                    ScheduledTaskRepository.listRuns(task.id, limit = 1, context = appContext)
                        .firstOrNull()
                        ?.let { run -> task to run }
                }
                val decisions = latestRuns.mapNotNull { (task, run) ->
                    val decisionId = run.pendingDecisionId ?: return@mapNotNull null
                    val checkpoint = AgentRunCheckpointStore
                        .pendingDecisionCheckpoint(appContext, run.id)
                        ?.decision
                    HomeDecisionUi(
                        decisionId = decisionId,
                        taskId = task.id,
                        runId = run.id,
                        summary = checkpoint?.actionScope ?: task.lastSummary.ifBlank { task.name },
                        taskTitle = task.name,
                        sourceLabel = TaskInboxSource.SCHEDULED.sourceType,
                        risk = null,
                        reversible = null,
                        requestedAtEpochMs = run.startedAt,
                    )
                } + AgentRunCheckpointStore.list(appContext).mapNotNull { checkpoint ->
                    val decision = AgentRunCheckpointStore.findPendingDecision(checkpoint.events)
                        ?: return@mapNotNull null
                    HomeDecisionUi(
                        decisionId = decision.decisionId,
                        taskId = decision.taskId,
                        runId = decision.runId,
                        summary = decision.actionScope,
                        taskTitle = "",
                        sourceLabel = TaskInboxSource.CHAT.sourceType,
                        risk = null,
                        reversible = null,
                        requestedAtEpochMs = checkpoint.updatedAt,
                        conversationId = AgentUiHandoffPayload
                            .from(checkpoint.handoff.payload)
                            .conversationId
                            .ifBlank { null },
                    )
                }.distinctBy(HomeDecisionUi::decisionId)
                HomeDashboardFacts(
                    activeRuns = active,
                    scheduledRuns = latestRuns.associate { (_, run) -> run.id to run },
                    scheduledTasks = tasks.associateBy(ScheduledTask::id),
                    decisions = decisions,
                    completions = AgentRuntimeResultStore.list(appContext),
                    notificationDismissed = AgentExecutionService.isS05Dismissed(),
                ).also { facts ->
                    // S02 只发布已从 checkpoint 读出的 Decision；文案去重与裁决撤销由发布器负责。
                    PendingDecisionNotificationCenter.present(
                        appContext,
                        facts.decisions.map { decision ->
                            PendingDecisionNotice(
                                decisionId = decision.decisionId,
                                taskId = decision.taskId,
                                runId = decision.runId,
                                actionScope = decision.summary,
                                conversationId = decision.conversationId,
                                destination = if (decision.conversationId != null) {
                                    ai.xiaole.app.agent.runtime.DecisionDestination.CONVERSATION
                                } else {
                                    ai.xiaole.app.agent.runtime.DecisionDestination.SCHEDULED_TASK
                                },
                            )
                        },
                    )
                }
            }

        private val ATTENTION_STATUSES = setOf(
            ScheduledTaskRunStatus.WAITING_FOR_DECISION,
            ScheduledTaskRunStatus.UNKNOWN_RESULT,
            ScheduledTaskRunStatus.FAILED,
            ScheduledTaskRunStatus.TIMEOUT,
            ScheduledTaskRunStatus.INTERRUPTED,
        )
    }
}

private fun ScheduledTaskRunStatus.toHomeStatus(): HomeRunStatus = when (this) {
    ScheduledTaskRunStatus.RUNNING -> HomeRunStatus.RUNNING
    ScheduledTaskRunStatus.WAITING_FOR_DECISION -> HomeRunStatus.AWAITING_DECISION
    ScheduledTaskRunStatus.DELIVERED,
    ScheduledTaskRunStatus.NO_CHANGE,
    -> HomeRunStatus.SUCCEEDED
    ScheduledTaskRunStatus.FAILED -> HomeRunStatus.FAILED
    ScheduledTaskRunStatus.TIMEOUT -> HomeRunStatus.FAILED
    ScheduledTaskRunStatus.CANCELLED -> HomeRunStatus.CANCELLED
    ScheduledTaskRunStatus.SKIPPED -> HomeRunStatus.SKIPPED
    ScheduledTaskRunStatus.INTERRUPTED -> HomeRunStatus.INTERRUPTED
    ScheduledTaskRunStatus.UNKNOWN_RESULT -> HomeRunStatus.UNKNOWN_RESULT
}
