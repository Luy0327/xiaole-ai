package ai.xiaole.app.ui.screens.inbox

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import ai.xiaole.app.ui.components.statusColor
import ai.xiaole.app.ui.design.LocalMotionLevel
import ai.xiaole.app.ui.design.MotionLevel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.StatusIndicator
import ai.xiaole.app.ui.components.TopBarActionButton
import ai.xiaole.app.ui.design.LumenSegmented
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.ui.screens.scheduled.rememberScheduledTasksSection
import ai.xiaole.app.ui.screens.scheduled.scheduledTaskItems
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskUiFormatting
import ai.xiaole.app.ui.state.TaskInboxProjection
import ai.xiaole.app.ui.state.TaskInboxSource
import ai.xiaole.app.ui.state.TaskInboxTask
import ai.xiaole.app.ui.state.taskInboxVisible
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import ai.xiaole.app.ui.components.OutlinedFormField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Add

/** 任务枢纽：收件箱三段 + 计划分段（改造方案 §2.1）；输入只读展示投影，动作全部回源。 */
@Composable
internal fun TaskInboxScreen(
    tasks: List<TaskInboxTask>,
    onBack: () -> Unit,
    onOpenTask: (TaskInboxTask) -> Unit,
    onOpenDecision: (TaskInboxTask) -> Unit,
    initialSegment: AppRoute.Tasks.Segment,
    onNavigate: (AppRoute) -> Unit,
    onCreateScheduled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val projection = TaskInboxProjection.build(tasks)
    var segment by rememberSaveable(initialSegment) { mutableIntStateOf(initialSegment.ordinal) }
    val scheduled = rememberScheduledTasksSection()
    var query by rememberSaveable { mutableStateOf("") }
    val selected = AppRoute.Tasks.Segment.entries.getOrElse(segment) { AppRoute.Tasks.Segment.ATTENTION }
    val openPrimaryTask: (TaskInboxTask) -> Unit = { task ->
        if (task.pendingDecisionId != null) onOpenDecision(task) else onOpenTask(task)
    }
    val source = when (selected) {
        AppRoute.Tasks.Segment.ATTENTION -> projection.needsAttention
        AppRoute.Tasks.Segment.RUNNING -> projection.inProgress
        AppRoute.Tasks.Segment.SCHEDULED -> emptyList()
        AppRoute.Tasks.Segment.HISTORY -> projection.history
    }
    val visible = taskInboxVisible(source, query)

    ScaffoldPage(
        title = stringResource(R.string.route_tasks),
        onBack = onBack,
        modifier = modifier,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Glass.Add,
                contentDescription = stringResource(R.string.ui2_inbox_new_scheduled),
                onClick = onCreateScheduled,
            )
        },
    ) {
        item(key = "segments") {
            val labels = listOf(
                stringResource(R.string.ui2_inbox_needs_attention),
                stringResource(R.string.ui2_inbox_in_progress),
                stringResource(R.string.ui2_inbox_scheduled),
                stringResource(R.string.ui2_inbox_history),
            )
            LumenSegmented(
                items = labels,
                selectedIndex = selected.ordinal,
                onSelect = { segment = it },
                badges = listOf(projection.needsAttention.size, projection.inProgress.size, null, null),
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            )
        }
        if (selected == AppRoute.Tasks.Segment.SCHEDULED) {
            scheduledTaskItems(scheduled, onNavigate)
            return@ScaffoldPage
        }
        item(key = "search") {
            val searchState = rememberDraftTextFieldState(query) { query = it }
            OutlinedFormField(
                state = searchState,
                enabled = true,
                label = stringResource(R.string.ui2_inbox_search),
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth().padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            )
        }
        if (selected == AppRoute.Tasks.Segment.ATTENTION && query.isBlank() && projection.decisionQueue.isNotEmpty()) {
            item(key = "decision_queue_title") {
                Text(
                    text = stringResource(R.string.ui2_inbox_decision_queue, projection.decisionQueue.size),
                    color = Lumen.colors.label2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8),
                )
            }
            items(
                count = projection.decisionQueue.size,
                key = { index -> "decision:${projection.decisionQueue[index].id}" },
            ) { index ->
                TaskInboxRow(
                    task = projection.decisionQueue[index],
                    highlighted = true,
                    modifier = Modifier.animateItem(),
                    onOpenTask = { openPrimaryTask(projection.decisionQueue[index]) },
                )
            }
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                val emptyRes = when {
                    query.isNotBlank() -> R.string.ui2_inbox_empty_search
                    selected == AppRoute.Tasks.Segment.ATTENTION -> R.string.ui2_inbox_empty_attention
                    selected == AppRoute.Tasks.Segment.RUNNING -> R.string.ui2_inbox_empty_running
                    else -> R.string.ui2_inbox_empty_history
                }
                LumenEmptyCard(title = stringResource(emptyRes))
            }
        } else {
            items(
                count = visible.size,
                key = { index -> "${selected.name}:${visible[index].source.sourceType}:${visible[index].id}" },
            ) { index ->
                val task = visible[index]
                // 队头已在独立待确认队列区展示，避免同一 Decision 一行两入口。
                val isQueuedDuplicate = selected == AppRoute.Tasks.Segment.ATTENTION && query.isBlank() &&
                    projection.decisionQueue.any { it.id == task.id && it.source == task.source }
                if (!isQueuedDuplicate) {
                    TaskInboxRow(
                        task = task,
                        highlighted = task.lastStatus == ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                        modifier = Modifier.animateItem(),
                        onOpenTask = { openPrimaryTask(task) },
                    )
                }
            }
        }
    }
}

/**
 * 收件箱任务行（改造方案 §3.4）：状态用形状图标 + 文字 + 颜色三重编码；
 * 待决定行左侧显示色条，运行中行底部显示流动进度光带。
 */
@Composable
private fun TaskInboxRow(
    task: TaskInboxTask,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onOpenTask: () -> Unit,
) {
    val accent = statusColor(task.lastStatus)
    val running = task.lastStatus == ScheduledTaskRunStatus.RUNNING
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape)
            .clickable(onClick = onOpenTask),
    ) {
        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            if (highlighted) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(4.dp)
                        .background(accent),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (highlighted) 20.dp else 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusIndicator(status = task.lastStatus, modifier = Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = task.title.ifBlank { stringResource(taskInboxSourceLabel(task.source)) },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(taskInboxSourceLabel(task.source)) + " · " + task.summary.take(120),
                            modifier = Modifier.weight(1f),
                            color = Lumen.colors.label2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ScheduledTaskUiFormatting.formatTimestamp(task.updatedAt),
                            color = Lumen.colors.label2,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = taskInboxStatusLabel(task.lastStatus),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (running) {
                RunningBand(accent, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** 运行中光带：不确定进度，光段来回流动（v2 §9.15）；动效关闭时为静态细线。 */
@Composable
private fun RunningBand(color: Color, modifier: Modifier = Modifier) {
    val animate = LocalMotionLevel.current != MotionLevel.Off
    val offset = if (animate) {
        val transition = rememberInfiniteTransition(label = "runningBand")
        val v by transition.animateFloat(
            initialValue = -0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
            label = "runningBandOffset",
        )
        v
    } else null
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        drawRect(color.copy(alpha = 0.18f))
        if (offset == null) {
            drawRect(color.copy(alpha = 0.6f))
        } else {
            val w = size.width * 0.3f
            drawRect(color, topLeft = Offset(size.width * offset, 0f), size = Size(w, size.height))
        }
    }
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
