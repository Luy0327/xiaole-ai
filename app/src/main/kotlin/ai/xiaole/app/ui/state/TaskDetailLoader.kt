package ai.xiaole.app.ui.state

import android.content.Context
import ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.archive.AgentRuntimeResultStore
import ai.xiaole.app.agent.runtime.ChatTaskId
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunContext
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.model.TaskDetailDecision
import ai.xiaole.app.ui.model.TaskDetailReceipt
import ai.xiaole.app.ui.model.TaskDetailUi
import ai.xiaole.app.ui.model.TaskDetailUiState
import ai.xiaole.app.ui.model.TaskDetailTimelineEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class TaskDetailOrigin { ACTIVE, COMPLETED, ARCHIVED }

/** Minimal source-neutral facts passed from the persistent stores into the pure resolver. */
internal data class TaskDetailRecord(
    val sourceType: String,
    val sourceTaskId: String,
    val runId: String,
    val conversationId: String? = null,
    val archiveSource: String? = null,
    val title: String,
    val status: ScheduledTaskRunStatus?,
    val createdAt: Long,
    val summary: String,
    val origin: TaskDetailOrigin,
    val acknowledgeRuntimeResult: Boolean = false,
    val pendingDecision: PendingDecision? = null,
    val checkpointAvailable: Boolean = true,
    val progressPercent: Int? = null,
    val completedSteps: Int? = null,
)

internal fun resolveTaskDetail(
    sourceType: String,
    sourceTaskId: String,
    runId: String?,
    records: List<TaskDetailRecord>,
    sourcesAvailable: Boolean = true,
): TaskDetailUiState {
    val matching = records.filter {
        it.sourceType == sourceType &&
            it.sourceTaskId == sourceTaskId &&
            (runId == null || it.runId == runId)
    }
    if (matching.isEmpty()) return if (sourcesAvailable) TaskDetailUiState.Missing else TaskDetailUiState.Unavailable
    if (matching.any { !it.checkpointAvailable }) {
        return TaskDetailUiState.Unavailable
    }

    val selectedByRun = matching.groupBy(TaskDetailRecord::runId).values.mapNotNull { runRecords ->
        runRecords.maxWithOrNull(
            compareBy<TaskDetailRecord> { if (it.pendingDecision != null) 4 else it.origin.precedence }
                .thenBy { it.createdAt },
        )
    }
    val selected = if (runId != null) {
        selectedByRun.singleOrNull()
    } else {
        selectedByRun.maxWithOrNull(compareBy<TaskDetailRecord> { it.createdAt }.thenBy { it.runId })
    } ?: return TaskDetailUiState.Missing
    val decision = matching.asSequence()
        .mapNotNull(TaskDetailRecord::pendingDecision)
        .firstOrNull { it.runId == selected.runId }

    return TaskDetailUiState.Ready(
        TaskDetailUi(
            sourceType = sourceType,
            sourceTaskId = sourceTaskId,
            runId = selected.runId,
            conversationId = selected.conversationId,
            archiveSource = selected.archiveSource,
            title = selected.title,
            status = selected.status,
            createdAt = selected.createdAt,
            summary = selected.summary,
            progressPercent = selected.progressPercent,
            completedSteps = selected.completedSteps,
            acknowledgeRuntimeResult = matching.any {
                it.runId == selected.runId && it.origin == TaskDetailOrigin.COMPLETED && it.acknowledgeRuntimeResult
            },
            pendingDecision = decision?.let {
                TaskDetailDecision(
                    decisionId = it.decisionId,
                    taskId = it.taskId,
                    runId = it.runId,
                    actionScope = it.actionScope,
                    onReject = it.onReject,
                    conversationId = selected.conversationId,
                )
            },
            timeline = selectedByRun.sortedWith(
                compareByDescending<TaskDetailRecord> { it.createdAt }.thenBy { it.runId },
            ).map {
                TaskDetailTimelineEntry(
                    runId = it.runId,
                    status = it.status,
                    createdAt = it.createdAt,
                    summary = it.summary,
                )
            },
        ),
    )
}

internal fun orderTaskDetailReceipts(
    taskId: String,
    relatedRunIds: Set<String> = emptySet(),
    receipts: List<AgentActionReceipt>,
): List<TaskDetailReceipt> = receipts
    .asSequence()
    .filter { it.taskId == taskId || it.runId in relatedRunIds }
    .sortedWith(compareByDescending<AgentActionReceipt> { it.createdAt }.thenBy { it.id })
    .map {
        TaskDetailReceipt(
            id = it.id,
            runId = it.runId,
            taskId = it.taskId,
            decisionId = it.decisionId,
            toolName = it.toolName,
            domain = it.domain,
            risk = it.risk,
            reversible = it.reversible,
            target = it.target,
            summary = it.summary,
            createdAt = it.createdAt,
        )
    }
    .toList()

internal fun taskDetailRecordsFromSources(
    activeRuns: List<AgentRuntimeWire.ActiveRunSnapshot>,
    checkpoints: List<AgentRunCheckpointStore.Checkpoint>,
    completedRuns: List<AgentRuntimeWire.CompletedRun>,
    archivedRuns: List<AgentRunArchiveStore.ArchivedRun>,
    conversationTitles: Map<String, String> = emptyMap(),
): List<TaskDetailRecord> {
    val records = mutableListOf<TaskDetailRecord>()
    val checkpointsByRun = checkpoints.associateBy { it.runId }

    checkpoints.forEach { checkpoint ->
        val decision = AgentRunCheckpointStore.findPendingDecision(checkpoint.events) ?: return@forEach
        val taskId = taskDetailIdentity(checkpoint.handoff, checkpoint.runId)
        val sourceType = taskDetailSourceType(checkpoint.handoff.source, checkpoint.handoff.payload) ?: return@forEach
        val payload = AgentUiHandoffPayload.from(checkpoint.handoff.payload)
        val external = AgentExternalArchivePayload.from(checkpoint.handoff.payload)
        records += TaskDetailRecord(
            sourceType = sourceType,
            sourceTaskId = taskId,
            runId = checkpoint.runId,
            conversationId = payload.conversationId.takeIf(String::isNotBlank) ?: external?.conversationKey,
            title = payload.conversationId.let(conversationTitles::get).orEmpty(),
            status = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
            createdAt = checkpoint.updatedAt,
            summary = decision.actionScope,
            origin = TaskDetailOrigin.ACTIVE,
            pendingDecision = decision,
        )
    }

    activeRuns.forEach { run ->
        val checkpoint = checkpointsByRun[run.runId]
        val handoffSource = checkpoint?.handoff?.source ?: run.handoffSource
        val externalPayload = checkpoint?.handoff?.payload?.let(AgentExternalArchivePayload::from)
        val sourceType = taskDetailSourceType(handoffSource, checkpoint?.handoff?.payload)
            ?: return@forEach
        val taskId = checkpoint?.let { taskDetailIdentity(it.handoff, run.runId) }
            ?: if (handoffSource == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE &&
                externalPayload?.let { ScheduledTaskRunContext.fromAdapterPayload(it.adapterPayload) }
                    ?.sessionMode != ScheduledTaskSessionMode.DEDICATED
            ) {
                run.runId
            } else {
                run.conversationId.takeIf { it.isNotBlank() }?.let { ChatTaskId.legacyFallback(it, run.runId) }
            }
            ?: return@forEach
        val payload = checkpoint?.let { AgentUiHandoffPayload.from(it.handoff.payload) }
        records += TaskDetailRecord(
            sourceType = sourceType,
            sourceTaskId = taskId,
            runId = run.runId,
            conversationId = payload?.conversationId?.takeIf(String::isNotBlank) ?: run.conversationId,
            title = payload?.conversationId?.let(conversationTitles::get).orEmpty(),
            status = ScheduledTaskRunStatus.RUNNING,
            createdAt = checkpoint?.createdAt ?: 0L,
            summary = "",
            origin = TaskDetailOrigin.ACTIVE,
            checkpointAvailable = checkpoint?.let { !it.eventsCorrupt } == true,
        )
    }

    completedRuns.forEach { run ->
        val task = TaskInboxTask.fromCompletedRun(run)
        records += task.toDetailRecord(
            runId = task.runId ?: run.result.runId,
            origin = TaskDetailOrigin.COMPLETED,
            checkpointAvailable = true,
            archiveSource = run.handoff.source,
        )
    }
    archivedRuns.forEach { run ->
        val task = TaskInboxTask.fromArchivedRun(run)
        records += task.toDetailRecord(
            runId = task.runId ?: run.result.runId,
            origin = TaskDetailOrigin.ARCHIVED,
            checkpointAvailable = true,
            archiveSource = run.handoff.source,
        )
    }
    return records
}

private fun taskDetailSourceType(handoffSource: String, payload: String?): String? = when (handoffSource) {
    AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE -> TaskInboxSource.CHAT.sourceType
    AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE -> TaskInboxSource.SCHEDULED.sourceType
    else -> payload?.let(AgentExternalArchivePayload::from)?.let { TaskInboxSource.SYSTEM.sourceType }
}

private fun taskDetailIdentity(handoff: AgentRuntimeWire.EntryHandoff, runId: String): String {
    if (handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
        return AgentUiHandoffPayload.from(handoff.payload).taskIdOrFallback(runId)
    }
    val external = AgentExternalArchivePayload.from(handoff.payload)
    val scheduled = external?.let { ScheduledTaskRunContext.fromAdapterPayload(it.adapterPayload) }
    if (handoff.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE) {
        return scheduled?.takeIf { it.sessionMode == ScheduledTaskSessionMode.DEDICATED }?.taskId
            ?: runId.ifBlank { handoff.id }
    }
    return external?.conversationKey ?: runId.ifBlank { handoff.id }
}

internal suspend fun loadTaskDetail(
    context: Context,
    sourceType: String,
    sourceTaskId: String,
    runId: String?,
    conversationTitles: Map<String, String> = emptyMap(),
): TaskDetailUiState = withContext(Dispatchers.IO) {
    runCatching {
        val checkpoints = AgentRunCheckpointStore.list(context)
        val completedRuns = AgentRuntimeResultStore.list(context)
        val archivedRuns = AgentRunArchiveStore.list(context)
        val activeRunsQuery = AgentRuntimeClient(context, AndroidAgentLogger).queryActiveRuns()
        val activeRuns = (activeRunsQuery as? AgentRuntimeClient.ActiveRunsQuery.Known)?.runs.orEmpty()
        val records = taskDetailRecordsFromSources(
            activeRuns = activeRuns,
            checkpoints = checkpoints,
            completedRuns = completedRuns,
            archivedRuns = archivedRuns,
            conversationTitles = conversationTitles,
        )
        val sourceHasRecords = records.any { it.sourceType == sourceType }
        val resolved = resolveTaskDetail(
            sourceType = sourceType,
            sourceTaskId = sourceTaskId,
            runId = runId,
            records = records,
            sourcesAvailable = sourceHasRecords || activeRunsQuery is AgentRuntimeClient.ActiveRunsQuery.Known,
        )
        if (resolved is TaskDetailUiState.Ready) {
            resolved.copy(
                detail = resolved.detail.copy(
                    receipts = orderTaskDetailReceipts(
                        sourceTaskId,
                        relatedRunIds = resolved.detail.timeline.mapTo(mutableSetOf()) { it.runId },
                        receipts = AgentActionReceiptStore.list(context, limit = 200),
                    ),
                ),
            )
        } else {
            resolved
        }
    }.getOrElse { TaskDetailUiState.Unavailable }
}

private fun TaskInboxTask.toDetailRecord(
    runId: String,
    origin: TaskDetailOrigin,
    checkpointAvailable: Boolean,
    archiveSource: String? = null,
): TaskDetailRecord = TaskDetailRecord(
    sourceType = source.sourceType,
    sourceTaskId = id,
    runId = runId,
    conversationId = conversationId,
    archiveSource = archiveSource,
    title = title,
    status = lastStatus,
    createdAt = updatedAt,
    summary = summary,
    origin = origin,
    acknowledgeRuntimeResult = acknowledgeRuntimeResult,
    checkpointAvailable = checkpointAvailable,
)

private val TaskDetailOrigin.precedence: Int
    get() = when (this) {
        TaskDetailOrigin.ACTIVE -> 1
        TaskDetailOrigin.ARCHIVED -> 2
        TaskDetailOrigin.COMPLETED -> 3
    }
