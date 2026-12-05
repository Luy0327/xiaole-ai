package ai.xiaole.app.ui.screens.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskUiFormatting
import ai.xiaole.app.ui.state.TaskInboxProjection
import ai.xiaole.app.ui.state.TaskInboxSource
import ai.xiaole.app.ui.state.TaskInboxTask
import ai.xiaole.app.ui.state.taskInboxVisible
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class InboxSegment { ATTENTION, RUNNING, HISTORY }

/** P35 统一任务收件箱；输入只读展示投影，动作全部回源。 */
@Composable
internal fun TaskInboxScreen(
    tasks: List<TaskInboxTask>,
    onBack: () -> Unit,
    onOpenTask: (TaskInboxTask) -> Unit,
    onOpenDecision: (TaskInboxTask) -> Unit,
    onOpenScheduled: () -> Unit,
    onCreateScheduled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val projection = TaskInboxProjection.build(tasks)
    var segment by rememberSaveable { mutableIntStateOf(InboxSegment.ATTENTION.ordinal) }
    var query by rememberSaveable { mutableStateOf("") }
    val selected = InboxSegment.entries.getOrElse(segment) { InboxSegment.ATTENTION }
    val source = when (selected) {
        InboxSegment.ATTENTION -> projection.needsAttention
        InboxSegment.RUNNING -> projection.inProgress
        InboxSegment.HISTORY -> projection.history
    }
    val visible = taskInboxVisible(source, query)

    ScaffoldPage(
        title = stringResource(R.string.ui2_inbox_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "schedule_actions") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.ui2_inbox_scheduled),
                    onClick = onOpenScheduled,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.ui2_inbox_new_scheduled),
                    onClick = onCreateScheduled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item(key = "segments") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InboxSegment.entries.forEach { item ->
                    val label = when (item) {
                        InboxSegment.ATTENTION -> stringResource(R.string.ui2_inbox_needs_attention)
                        InboxSegment.RUNNING -> stringResource(R.string.ui2_inbox_in_progress)
                        InboxSegment.HISTORY -> stringResource(R.string.ui2_inbox_history)
                    }
                    TextButton(
                        text = (if (selected == item) "● " else "") + label,
                        onClick = { segment = item.ordinal },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item(key = "search") {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.ui2_inbox_search),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (selected == InboxSegment.ATTENTION && query.isBlank() && projection.decisionQueue.isNotEmpty()) {
            item(key = "decision_queue_title") {
                Text(
                    text = stringResource(R.string.ui2_inbox_decision_queue, projection.decisionQueue.size),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(
                count = projection.decisionQueue.size,
                key = { index -> "decision:${projection.decisionQueue[index].id}" },
            ) { index ->
                TaskInboxRow(
                    task = projection.decisionQueue[index],
                    highlighted = true,
                    onOpenTask = { onOpenTask(projection.decisionQueue[index]) },
                    onOpenDecision = { onOpenDecision(projection.decisionQueue[index]) },
                )
            }
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                val emptyRes = when {
                    query.isNotBlank() -> R.string.ui2_inbox_empty_search
                    selected == InboxSegment.ATTENTION -> R.string.ui2_inbox_empty_attention
                    selected == InboxSegment.RUNNING -> R.string.ui2_inbox_empty_running
                    else -> R.string.ui2_inbox_empty_history
                }
                Text(
                    text = stringResource(emptyRes),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
        } else {
            items(
                count = visible.size,
                key = { index -> "${selected.name}:${visible[index].source.sourceType}:${visible[index].id}" },
            ) { index ->
                val task = visible[index]
                // 队头已在独立待确认队列区展示，避免同一 Decision 一行两入口。
                val isQueuedDuplicate = selected == InboxSegment.ATTENTION && query.isBlank() &&
                    projection.decisionQueue.any { it.id == task.id && it.source == task.source }
                if (!isQueuedDuplicate) {
                    TaskInboxRow(
                        task = task,
                        highlighted = task.lastStatus == ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                        onOpenTask = { onOpenTask(task) },
                        onOpenDecision = { onOpenDecision(task) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskInboxRow(
    task: TaskInboxTask,
    highlighted: Boolean,
    onOpenTask: () -> Unit,
    onOpenDecision: () -> Unit,
) {
    val borderColor = if (highlighted) MiuixTheme.colorScheme.primary else Color.Transparent
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenTask),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusDot(status = task.lastStatus)
                Text(
                    text = task.title.ifBlank { stringResource(taskInboxSourceLabel(task.source)) },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = taskInboxStatusLabel(task.lastStatus),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
            }
            Text(
                text = stringResource(taskInboxSourceLabel(task.source)) + " · " + task.summary,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (task.lastStatus == ScheduledTaskRunStatus.WAITING_FOR_DECISION) {
                TextButton(text = stringResource(R.string.ui2_inbox_go_decision), onClick = onOpenDecision)
            } else {
                TextButton(text = stringResource(R.string.ui2_inbox_open_task), onClick = onOpenTask)
            }
        }
    }
}

@Composable
private fun StatusDot(status: ScheduledTaskRunStatus?) {
    val color = when (status) {
        ScheduledTaskRunStatus.RUNNING -> MiuixTheme.colorScheme.primary
        ScheduledTaskRunStatus.WAITING_FOR_DECISION,
        ScheduledTaskRunStatus.UNKNOWN_RESULT,
        -> Color(0xFFE0A21A)
        ScheduledTaskRunStatus.FAILED,
        ScheduledTaskRunStatus.TIMEOUT,
        ScheduledTaskRunStatus.INTERRUPTED,
        -> Color(0xFFD9534F)
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
}

private fun taskInboxSourceLabel(source: TaskInboxSource): Int = when (source) {
    TaskInboxSource.CHAT -> R.string.ui2_inbox_source_chat
    TaskInboxSource.SCHEDULED -> R.string.ui2_inbox_source_scheduled
    TaskInboxSource.SYSTEM -> R.string.ui2_inbox_source_system
}

@Composable
private fun taskInboxStatusLabel(status: ScheduledTaskRunStatus?): String = when (status) {
    null -> stringResource(R.string.ui2_inbox_status_never_run)
    else -> ScheduledTaskUiFormatting.statusLabel(status, runningNow = false)
}
