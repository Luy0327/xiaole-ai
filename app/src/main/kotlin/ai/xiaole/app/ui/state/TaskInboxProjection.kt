package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunContext
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.data.model.ScheduledTaskRunStatus

/** P35 任务来源（与统一任务投影的 sourceType 对齐，展示层不复制执行状态）。 */
internal enum class TaskInboxSource(val sourceType: String) {
    CHAT("chat"),
    SCHEDULED("scheduled_task"),
    SYSTEM("system"),
}

internal fun TaskInboxTask.toTaskDetailRoute(): AppRoute.TaskDetail = when (source) {
    TaskInboxSource.CHAT -> AppRoute.TaskDetail(source.sourceType, id)
    TaskInboxSource.SYSTEM -> AppRoute.TaskDetail(source.sourceType, id, runId)
    TaskInboxSource.SCHEDULED -> if (isolatedScheduledRun && runId != null) {
        AppRoute.TaskDetail(source.sourceType, id, runId, readOnly = true)
    } else {
        AppRoute.TaskDetail(source.sourceType, id)
    }
}

/**
 * P35 收件箱的**只读展示投影**：状态来自 [ScheduledTask.lastStatus] 等既有事实源。
 * 不持久化、不派生第二份 Run/Task 状态。
 */
internal data class TaskInboxTask(
    val id: String,
    val title: String,
    val source: TaskInboxSource,
    val lastStatus: ScheduledTaskRunStatus?,
    val updatedAt: Long,
    val lastRunAt: Long,
    val summary: String,
    val pendingDecisionId: String?,
    val runId: String? = null,
    val conversationId: String? = null,
    val acknowledgeRuntimeResult: Boolean = false,
    val isolatedScheduledRun: Boolean = false,
) {
    companion object {
        fun fromScheduled(task: ScheduledTask, pendingDecisionId: String?, runId: String? = null): TaskInboxTask =
            TaskInboxTask(
                id = task.id,
                title = task.name,
                source = TaskInboxSource.SCHEDULED,
                lastStatus = task.lastStatus,
                updatedAt = task.updatedAt,
                lastRunAt = task.lastRunAt ?: task.updatedAt,
                summary = task.lastSummary,
                pendingDecisionId = pendingDecisionId,
                runId = runId,
            )

        fun fromActiveChatRun(
            run: AgentRuntimeWire.ActiveRunSnapshot,
            taskId: String,
            title: String,
            startedAt: Long,
        ): TaskInboxTask =
            TaskInboxTask(
                id = taskId,
                title = title,
                source = TaskInboxSource.CHAT,
                lastStatus = ScheduledTaskRunStatus.RUNNING,
                updatedAt = startedAt,
                lastRunAt = startedAt,
                summary = "",
                pendingDecisionId = null,
                runId = run.runId,
                conversationId = run.conversationId,
            )

        fun fromCompletedRun(run: AgentRuntimeWire.CompletedRun): TaskInboxTask {
            val isChat = run.handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE
            val isScheduled = run.handoff.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE
            val payload = AgentUiHandoffPayload.from(run.handoff.payload)
            val external = AgentExternalArchivePayload.from(run.handoff.payload)
            val scheduled = external?.let {
                ScheduledTaskRunContext.fromAdapterPayload(it.adapterPayload)
            }
            val scheduledTaskId = scheduled?.takeIf { it.sessionMode == ScheduledTaskSessionMode.DEDICATED }
                ?.taskId
            val isolatedScheduledRun = isScheduled && scheduled?.sessionMode == ScheduledTaskSessionMode.ISOLATED
            return TaskInboxTask(
                id = when {
                    isChat -> payload.taskIdOrFallback(run.result.runId)
                    scheduledTaskId != null -> scheduledTaskId
                    isScheduled -> run.result.runId.ifBlank { run.handoff.id }
                    external != null -> external.conversationKey
                    else -> run.result.runId.ifBlank { run.handoff.id }
                },
                title = external?.title.orEmpty().ifBlank { payload.conversationId },
                source = when {
                    isChat -> TaskInboxSource.CHAT
                    isScheduled -> TaskInboxSource.SCHEDULED
                    else -> TaskInboxSource.SYSTEM
                },
                lastStatus = if (run.result.ok) ScheduledTaskRunStatus.DELIVERED else ScheduledTaskRunStatus.FAILED,
                updatedAt = run.createdAt,
                lastRunAt = run.createdAt,
                summary = if (run.result.ok) run.result.content else run.result.error.orEmpty(),
                pendingDecisionId = null,
                runId = run.result.runId.ifBlank { run.handoff.id },
                conversationId = if (isChat) payload.conversationId.ifBlank { null } else external?.conversationKey,
                acknowledgeRuntimeResult = !isScheduled,
                isolatedScheduledRun = isolatedScheduledRun,
            )
        }

        /** 外部入口归档按既有 ChatTaskId 归组；摘要是结果元数据，不复制到执行事实源。 */
        fun fromArchivedRun(run: AgentRunArchiveStore.ArchivedRun): TaskInboxTask {
            val isChat = run.handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE
            val isScheduled = run.handoff.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE
            val external = AgentExternalArchivePayload.from(run.handoff.payload)
            val payload = AgentUiHandoffPayload.from(run.handoff.payload)
            val scheduled = external?.let { ScheduledTaskRunContext.fromAdapterPayload(it.adapterPayload) }
            val taskId = if (isChat) {
                chatTaskKey(
                    runId = run.result.runId,
                    conversationId = payload.conversationId,
                    handoffPayload = run.handoff.payload,
                )
            } else if (isScheduled && scheduled?.sessionMode == ScheduledTaskSessionMode.DEDICATED) {
                scheduled.taskId
            } else if (isScheduled) {
                run.result.runId.ifBlank { run.handoff.id }
            } else {
                external?.conversationKey ?: run.result.runId
            }
            return TaskInboxTask(
                id = taskId,
                title = external?.title.orEmpty(),
                source = when {
                    isChat -> TaskInboxSource.CHAT
                    isScheduled -> TaskInboxSource.SCHEDULED
                    else -> TaskInboxSource.SYSTEM
                },
                lastStatus = if (run.result.ok) ScheduledTaskRunStatus.DELIVERED else ScheduledTaskRunStatus.FAILED,
                updatedAt = run.createdAt,
                lastRunAt = run.createdAt,
                summary = if (run.result.ok) run.result.content else run.result.error.orEmpty(),
                pendingDecisionId = null,
                runId = run.result.runId,
                conversationId = if (isChat) payload.conversationId.ifBlank { null } else external?.conversationKey,
                isolatedScheduledRun = isScheduled && scheduled?.sessionMode == ScheduledTaskSessionMode.ISOLATED,
            )
        }
    }
}

/** P35 搜索：仅检索展示投影的标题与摘要，不触碰 payload/密钥。 */
internal fun taskInboxVisible(tasks: List<TaskInboxTask>, query: String): List<TaskInboxTask> {
    val needle = query.trim()
    if (needle.isEmpty()) return tasks
    return tasks.filter { task ->
        task.title.contains(needle, ignoreCase = true) ||
            task.summary.contains(needle, ignoreCase = true)
    }
}

/** P35 分组与稳定顺序（纯函数，可单测；无 I/O）。 */
internal data class TaskInboxProjection(
    val needsAttention: List<TaskInboxTask>,
    val inProgress: List<TaskInboxTask>,
    val history: List<TaskInboxTask>,
) {
    /** 待确认队列：等待最久优先，同时间按稳定 id；新决策不会打乱既有顺序。 */
    val decisionQueue: List<TaskInboxTask> = needsAttention
        .filter { it.lastStatus == ScheduledTaskRunStatus.WAITING_FOR_DECISION }
        .sortedWith(compareBy<TaskInboxTask> { it.lastRunAt }.thenBy { it.id })

    val attentionCount: Int get() = needsAttention.size
    val runningCount: Int get() = inProgress.size
    val historyCount: Int get() = history.size

    companion object {
        fun build(tasks: List<TaskInboxTask>): TaskInboxProjection {
            val needsAttention = mutableListOf<TaskInboxTask>()
            val inProgress = mutableListOf<TaskInboxTask>()
            val history = mutableListOf<TaskInboxTask>()

            tasks.forEach { task ->
                when (task.lastStatus) {
                    ScheduledTaskRunStatus.RUNNING -> inProgress += task
                    ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                    ScheduledTaskRunStatus.UNKNOWN_RESULT,
                    ScheduledTaskRunStatus.FAILED,
                    ScheduledTaskRunStatus.TIMEOUT,
                    ScheduledTaskRunStatus.INTERRUPTED,
                    -> needsAttention += task
                    else -> history += task
                }
            }
            return TaskInboxProjection(
                needsAttention = needsAttention.sortedByDescending { it.updatedAt },
                inProgress = inProgress.sortedByDescending { it.updatedAt },
                history = history.sortedByDescending { it.updatedAt },
            )
        }
    }
}
