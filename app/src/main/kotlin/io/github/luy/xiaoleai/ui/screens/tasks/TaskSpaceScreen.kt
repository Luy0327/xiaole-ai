package io.github.luy.xiaoleai.ui.screens.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.approval.ApprovalCenter
import io.github.luy.xiaoleai.agent.goal.AgentGoalStatus
import io.github.luy.xiaoleai.agent.goal.ConversationTaskState
import io.github.luy.xiaoleai.data.model.RequestTaskStatus
import io.github.luy.xiaoleai.data.repository.ConversationTaskRepository
import io.github.luy.xiaoleai.data.repository.RequestTaskRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.model.ConversationSummaryUi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf

private sealed interface TaskStatesLoadState {
    data object Loading : TaskStatesLoadState
    data class Ready(val states: List<ConversationTaskState>) : TaskStatesLoadState
    data class Failed(val message: String) : TaskStatesLoadState
}

private enum class TaskGroup { ACTIVE, ATTENTION, PLANNED, HISTORY }

private data class TaskRow(
    val conversationId: String,
    val conversationTitle: String,
    val title: String,
    val group: TaskGroup,
    val statusNote: String,
    val completedSteps: Int,
    val totalSteps: Int,
    val updatedAtMs: Long,
    val executionDeviceId: String? = null,
    val executionDeviceName: String? = null,
    val requestStatus: RequestTaskStatus? = null,
    val retryPrompt: String? = null,
)

/**
 * 侧栏「任务」页：汇总各会话里的持续目标，按 进行中 / 待决定 / 历史 分组。
 * 每一行来自 ConversationTaskRepository 的同一份状态，点入回到原对话继续处理。
 */
@Composable
internal fun TaskSpaceScreen(
    conversations: List<ConversationSummaryUi>,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenRun: (String) -> Unit = {},
    onOpenTaskDetail: (String) -> Unit = onOpenConversation,
    onRetryRequest: (String, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val ids = remember(conversations) { conversations.map { it.id } }
    var retryKey by remember { mutableIntStateOf(0) }
    val taskLoadState by produceState<TaskStatesLoadState>(TaskStatesLoadState.Loading, ids, retryKey) {
        if (ids.isEmpty()) {
            value = TaskStatesLoadState.Ready(emptyList())
        } else {
            try {
                combine(ids.map { id -> ConversationTaskRepository.observe(context, id) }) { states -> states.toList() }
                    .collect { states -> value = TaskStatesLoadState.Ready(states) }
            } catch (failure: Throwable) {
                value = TaskStatesLoadState.Failed(
                    failure.localizedMessage?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName,
                )
            }
        }
    }
    val requests by RequestTaskRepository.state.collectAsStateWithLifecycle()
    val approvals by ApprovalCenter.state.collectAsStateWithLifecycle()
    val taskStates = (taskLoadState as? TaskStatesLoadState.Ready)?.states

    val tasks = remember(taskStates, conversations, requests) {
        val fromTasks = taskStates?.mapIndexedNotNull { index, state ->
            val conversation = conversations.getOrNull(index) ?: return@mapIndexedNotNull null
            val goal = state.goal
            if (goal != null) {
                val plan = state.plan
                TaskRow(
                    conversationId = conversation.id,
                    conversationTitle = conversation.title,
                    title = goal.objective.trim().replace('\n', ' ').take(120),
                    group = when (goal.status) {
                        AgentGoalStatus.ACTIVE -> TaskGroup.ACTIVE
                        AgentGoalStatus.PAUSED, AgentGoalStatus.BLOCKED -> TaskGroup.ATTENTION
                        AgentGoalStatus.COMPLETE -> TaskGroup.HISTORY
                    },
                    statusNote = goal.statusNote.trim().replace('\n', ' ').take(80),
                    completedSteps = plan?.completedCount ?: 0,
                    totalSteps = plan?.steps?.size ?: 0,
                    updatedAtMs = goal.updatedAtMs,
                    executionDeviceId = state.executionDeviceId,
                    executionDeviceName = state.executionDeviceName,
                )
            } else {
                val plan = state.plan ?: return@mapIndexedNotNull null
                TaskRow(
                    conversationId = conversation.id,
                    conversationTitle = conversation.title,
                    title = conversation.title,
                    group = TaskGroup.PLANNED,
                    statusNote = plan.explanation.trim().replace('\n', ' ').take(80),
                    completedSteps = plan.completedCount,
                    totalSteps = plan.steps.size,
                    updatedAtMs = plan.updatedAtMs,
                    executionDeviceId = state.executionDeviceId,
                    executionDeviceName = state.executionDeviceName,
                )
            }
        } ?: emptyList()
        val conversationsById = conversations.associateBy { it.id }
        val fromRequests = requests.mapNotNull { record ->
            val conversation = conversationsById[record.conversationId] ?: return@mapNotNull null
            TaskRow(
                conversationId = conversation.id,
                conversationTitle = conversation.title,
                title = record.title,
                group = if (record.status == RequestTaskStatus.RUNNING) TaskGroup.ACTIVE else TaskGroup.HISTORY,
                statusNote = if (record.detail.isNotBlank()) record.detail else record.resultPreview.take(80),
                completedSteps = 0,
                totalSteps = 0,
                updatedAtMs = record.updatedAtMs,
                executionDeviceId = record.executionDeviceId,
                executionDeviceName = record.executionDeviceName,
                requestStatus = record.status,
                retryPrompt = record.prompt.takeIf {
                    record.status == RequestTaskStatus.FAILED && record.prompt.isNotBlank()
                },
            )
        }
        (fromTasks + fromRequests).sortedByDescending { it.updatedAtMs }
    }

    val waiting = approvals.approvals
    val handoffs = approvals.handoffs
    ScaffoldPage(
        title = stringResource(R.string.maple_task_route_title),
        onBack = onBack,
    ) {
        when {
            taskLoadState is TaskStatesLoadState.Loading -> item(key = "tasks_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_task_loading))
            }
            taskLoadState is TaskStatesLoadState.Failed -> item(key = "tasks_error") {
                MapleErrorState(
                    message = (taskLoadState as TaskStatesLoadState.Failed).message,
                    onAction = { retryKey++ },
                )
            }
            tasks.isEmpty() && waiting.isEmpty() && handoffs.isEmpty() -> item(key = "tasks_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_task_empty_title),
                    summary = stringResource(R.string.maple_task_empty_summary),
                )
            }
            else -> {
                val active = tasks.filter { it.group == TaskGroup.ACTIVE }
                val attention = tasks.filter { it.group == TaskGroup.ATTENTION }
                val planned = tasks.filter { it.group == TaskGroup.PLANNED }
                val history = tasks.filter { it.group == TaskGroup.HISTORY }
                if (active.isNotEmpty()) {
                    settingsGroup(key = "tasks_active", titleRes = R.string.maple_task_section_active) {
                        active.forEach { task -> TaskRowPreference(task, onOpenTaskDetail, onOpenConversation, onRetryRequest) }
                    }
                }
                if (attention.isNotEmpty() || waiting.isNotEmpty() || handoffs.isNotEmpty()) {
                    settingsGroup(key = "tasks_attention", titleRes = R.string.maple_task_section_attention) {
                        waiting.forEach { item ->
                            MapleArrowPreference(
                                title = item.title,
                                summary = item.detail,
                                onClick = { onOpenRun(item.runId) },
                            )
                        }
                        handoffs.forEach { item ->
                            MapleArrowPreference(
                                title = item.title,
                                summary = item.detail,
                                onClick = { onOpenRun(item.runId) },
                            )
                        }
                        attention.forEach { task -> TaskRowPreference(task, onOpenTaskDetail, onOpenConversation, onRetryRequest) }
                    }
                }
                if (planned.isNotEmpty()) {
                    settingsGroup(key = "tasks_planned", titleRes = R.string.maple_task_section_planned) {
                        planned.forEach { task -> TaskRowPreference(task, onOpenTaskDetail, onOpenConversation, onRetryRequest) }
                    }
                }
                if (history.isNotEmpty()) {
                    settingsGroup(key = "tasks_history", titleRes = R.string.maple_task_section_history) {
                        history.forEach { task -> TaskRowPreference(task, onOpenTaskDetail, onOpenConversation, onRetryRequest) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRowPreference(
    task: TaskRow,
    onOpenTaskDetail: (String) -> Unit,
    onOpenConversation: (String) -> Unit,
    onRetryRequest: (String, String) -> Unit,
) {
    val title = if (task.conversationTitle.isBlank()) {
        stringResource(R.string.conversation_unnamed)
    } else {
        task.conversationTitle
    }
    val progress = if (task.totalSteps > 0) {
        stringResource(R.string.maple_task_progress_summary, task.completedSteps, task.totalSteps, title)
    } else {
        stringResource(R.string.maple_task_conversation_summary, title)
    }
    val device = task.executionDeviceName?.takeIf { it.isNotBlank() }?.let {
        stringResource(R.string.maple_task_device_named, it)
    } ?: task.executionDeviceId?.takeIf { it.isNotBlank() }?.let {
        stringResource(R.string.maple_task_device_named, it)
    } ?: stringResource(R.string.maple_task_device_unknown)
    val base = "$progress · $device"
    val note = when (task.requestStatus) {
        RequestTaskStatus.FAILED -> if (task.statusNote.isBlank()) {
            stringResource(R.string.maple_task_request_failed_no_reason)
        } else {
            stringResource(R.string.maple_task_request_failed, task.statusNote)
        }
        RequestTaskStatus.STOPPED -> stringResource(R.string.maple_task_request_stopped)
        else -> task.statusNote
    }
    val retry = task.retryPrompt
    val retryHint = if (retry != null) stringResource(R.string.maple_task_retry_hint) else ""
    val withHint = if (retryHint.isNotEmpty()) {
        if (note.isNotBlank()) "$note · $retryHint" else retryHint
    } else {
        note
    }
    val summary = if (withHint.isNotBlank()) "$base · $withHint" else base
    MapleArrowPreference(
        title = task.title.ifBlank { stringResource(R.string.conversation_unnamed) },
        summary = summary,
        onClick = {
            when {
                retry != null -> onRetryRequest(task.conversationId, retry)
                // 一次性请求没有目标/计划，点入直接回到原对话；目标与计划任务才进任务详情。
                task.requestStatus != null -> onOpenConversation(task.conversationId)
                else -> onOpenTaskDetail(task.conversationId)
            }
        },
    )
}
