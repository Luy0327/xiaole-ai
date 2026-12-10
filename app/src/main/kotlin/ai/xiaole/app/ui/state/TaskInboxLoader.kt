package ai.xiaole.app.ui.state

import android.content.Context
import ai.xiaole.app.agent.runtime.DecisionDestination
import ai.xiaole.app.agent.runtime.PendingDecisionNotice
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.AgentRuntimeResultStore
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunContext
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun loadTaskInbox(
    context: Context,
    scheduledTasks: List<ScheduledTask>,
    conversationTitles: Map<String, String>,
): List<TaskInboxTask> = withContext(Dispatchers.IO) {
    val checkpoints = AgentRunCheckpointStore.list(context)
    val decisions = pendingTaskDecisions(checkpoints)
    val activeRuns = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient(context, ai.xiaole.app.core.AndroidAgentLogger)
        .queryActiveRuns()
        .let { (it as? ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient.ActiveRunsQuery.Known)?.runs.orEmpty() }
    val active = activeRuns.filter { it.handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }.mapNotNull { run ->
        val checkpoint = checkpoints.firstOrNull { it.runId == run.runId } ?: return@mapNotNull null
        val payload = AgentUiHandoffPayload.from(checkpoint.handoff.payload)
        val taskId = payload.taskIdOrFallback(run.runId)
        TaskInboxTask.fromActiveChatRun(run, taskId, conversationTitles[payload.conversationId].orEmpty(), checkpoint.createdAt)
    }

    val scheduled = scheduledTasks.map { task ->
        val run = ScheduledTaskRepository.listRuns(task.id, limit = 1, context = context).firstOrNull()
        TaskInboxTask.fromScheduled(task, run?.pendingDecisionId, run?.id)
    }
    val chatDecisions = decisions.filter { it.notice.destination == DecisionDestination.CONVERSATION }.map { (notice, updatedAt) ->
        TaskInboxTask(
            id = notice.taskId,
            title = notice.conversationId?.let(conversationTitles::get).orEmpty(),
            source = TaskInboxSource.CHAT,
            lastStatus = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
            updatedAt = updatedAt,
            lastRunAt = updatedAt,
            summary = notice.actionScope,
            pendingDecisionId = notice.decisionId,
            runId = notice.runId,
            conversationId = notice.conversationId,
        )
    }
    val archived = AgentRunArchiveStore.list(context).map(TaskInboxTask::fromArchivedRun)
    val completed = AgentRuntimeResultStore.list(context).map(TaskInboxTask::fromCompletedRun)
    mergeTaskInboxTasks(scheduled + chatDecisions + active + completed + archived)
}

internal fun mergeTaskInboxTasks(tasks: List<TaskInboxTask>): List<TaskInboxTask> {
    val merged = LinkedHashMap<Pair<TaskInboxSource, String>, TaskInboxTask>()
    tasks.forEach { candidate ->
        val sourceId = if (candidate.source == TaskInboxSource.SYSTEM) {
            candidate.runId ?: candidate.id
        } else {
            candidate.id
        }
        val key = candidate.source to sourceId
        val current = merged[key]
        if (current == null || candidate.precedence() > current.precedence() ||
            candidate.precedence() == current.precedence() && candidate.updatedAt > current.updatedAt ||
            candidate.precedence() == current.precedence() && candidate.updatedAt == current.updatedAt &&
            candidate.source == TaskInboxSource.CHAT && candidate.lastRunAt > current.lastRunAt
        ) {
            merged[key] = candidate
        }
    }
    return merged.values.toList()
}

private fun TaskInboxTask.precedence(): Int = when {
    lastStatus == ScheduledTaskRunStatus.WAITING_FOR_DECISION -> 5
    pendingDecisionId != null -> 4
    acknowledgeRuntimeResult -> 3
    lastStatus == ScheduledTaskRunStatus.RUNNING -> 2
    else -> 1
}

internal suspend fun restoreTaskDecisionNotifications(context: Context) = withContext(Dispatchers.IO) {
    PendingDecisionNotificationCenter.restore(context) {
        pendingTaskDecisions(AgentRunCheckpointStore.list(context)).map(PendingTaskDecision::notice)
    }
}

internal data class PendingTaskDecision(val notice: PendingDecisionNotice, val updatedAt: Long)

internal fun pendingTaskDecisions(
    checkpoints: List<AgentRunCheckpointStore.Checkpoint>,
): List<PendingTaskDecision> = checkpoints.mapNotNull { checkpoint ->
    val decision = AgentRunCheckpointStore.findPendingDecision(checkpoint.events) ?: return@mapNotNull null
    val conversationId = if (checkpoint.handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
        AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId.takeIf(String::isNotBlank)
    } else null
    val external = ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload.from(checkpoint.handoff.payload)
    val scheduled = external?.let { ScheduledTaskRunContext.fromAdapterPayload(it.adapterPayload) }
    PendingTaskDecision(
        notice = PendingDecisionNotice(
            decisionId = decision.decisionId,
            taskId = scheduled?.takeIf { it.sessionMode == ScheduledTaskSessionMode.DEDICATED }?.taskId
                ?: decision.taskId,
            runId = decision.runId,
            actionScope = decision.actionScope,
            conversationId = conversationId,
            destination = when {
                conversationId != null -> DecisionDestination.CONVERSATION
                checkpoint.handoff.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE -> DecisionDestination.SCHEDULED_TASK
                else -> DecisionDestination.APP_HOME
            },
        ),
        updatedAt = checkpoint.updatedAt,
    )
}.distinctBy { it.notice.decisionId }
