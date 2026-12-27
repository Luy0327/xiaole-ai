package io.github.luy.xiaoleai.ui.components.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.goal.AgentGoal
import io.github.luy.xiaoleai.agent.goal.AgentGoalStatus
import io.github.luy.xiaoleai.agent.goal.AgentPlanStepStatus
import io.github.luy.xiaoleai.agent.goal.AgentTaskPlan
import io.github.luy.xiaoleai.agent.goal.ConversationTaskState
import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.data.repository.ConversationTaskRepository
import io.github.luy.xiaoleai.ui.app.LocalAppearanceSettings
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleActionRow
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleExpand
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleMotion
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.SettingsGroupCard
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.SteppedSliderPreference
import io.github.luy.xiaoleai.ui.components.maple.animateMapleProgress
import io.github.luy.xiaoleai.ui.components.maple.color
import io.github.luy.xiaoleai.ui.components.maple.maplePressScale
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class GoalPanel { MODES, DETAILS }

@Immutable
internal data class AgentGoalModeUi(
    val conversationId: String? = null,
    val available: Boolean = false,
)

/** 订阅当前会话的目标与任务列表；Runtime 写入后界面立即更新。 */
@Composable
internal fun rememberConversationTasks(conversationId: String?): ConversationTaskState {
    val context = LocalContext.current
    val source = remember(conversationId) {
        conversationId?.let { ConversationTaskRepository.observe(context, it) }
            ?: flowOf(ConversationTaskState.EMPTY)
    }
    val state by source.collectAsStateWithLifecycle(initialValue = ConversationTaskState.EMPTY)
    return state
}

/** 输入栏控制行的目标按钮：与访问权限按钮同尺寸；点开目标与任务面板。 */
@Composable
internal fun AgentGoalButton(
    goal: AgentGoal?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberMapleHaptics()
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val ink = colors.onSurface.copy(alpha = 1f)
    val settings by AgentBehaviorSettingsRepository.state.collectAsStateWithLifecycle()
    val startsGoal = settings.taskMode == AgentTaskMode.GOAL && goal?.isOpen != true
    val accent = when {
        startsGoal -> MapleTone.Accent.color()
        goal?.status == AgentGoalStatus.ACTIVE -> MapleTone.Accent.color()
        goal?.status == AgentGoalStatus.BLOCKED -> MapleTone.Warning.color()
        else -> null
    }
    val contentColor by animateColorAsState(
        targetValue = accent ?: ink.copy(alpha = if (isDark) 0.58f else 0.54f),
        animationSpec = MapleMotion.fast(),
        label = "goal_content",
    )
    val bgColor by animateColorAsState(
        targetValue = accent?.copy(alpha = if (isDark) 0.18f else 0.10f)
            ?: ink.copy(alpha = if (isDark) 0.06f else 0.038f),
        animationSpec = MapleMotion.fast(),
        label = "goal_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = accent?.copy(alpha = if (isDark) 0.30f else 0.22f)
            ?: ink.copy(alpha = if (isDark) 0.10f else 0.065f),
        animationSpec = MapleMotion.fast(),
        label = "goal_border",
    )
    val stateLabel = when {
        startsGoal -> stringResource(R.string.goal_button_state_armed)
        goal != null -> goalStatusLabel(goal.status)
        else -> stringResource(R.string.goal_button_state_off)
    }
    val description = stringResource(R.string.goal_button, stateLabel)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(GoalButtonSize)
            .clip(CircleShape)
            .background(bgColor, CircleShape)
            .border(0.5.dp, borderColor, CircleShape)
            .glassPress(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onClick()
                },
            )
            .semantics { contentDescription = description },
    ) {
        MapleCrossfade(state = goal?.status == AgentGoalStatus.COMPLETE && !startsGoal) { complete ->
            Icon(
                imageVector = if (complete) Icons.Rounded.TaskAlt else Icons.Rounded.Flag,
                contentDescription = null,
                modifier = Modifier.size(GoalIconSize),
                tint = contentColor,
            )
        }
    }
}

/** 有目标或任务列表时在输入框上方展开进度条；收起动画期间保留最后的内容。 */
@Composable
internal fun AgentTaskStripSlot(
    tasks: ConversationTaskState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = tasks.goal != null || tasks.plan != null
    val shown = rememberLastNonNull(tasks.takeIf { visible })
    MapleExpand(visible = visible) {
        shown?.let { AgentTaskStrip(tasks = it, onClick = onClick, modifier = modifier) }
    }
}

/** 输入框上方的目标与任务进度条：一行状态、一行当前步骤或目标内容；点按打开面板。 */
@Composable
internal fun AgentTaskStrip(
    tasks: ConversationTaskState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val goal = tasks.goal
    val plan = tasks.plan
    val haptics = rememberMapleHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val tone = goal?.let { goalStatusTone(it.status) } ?: MapleTone.Accent
    val toneColor = tone.color()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .maplePressScale(interactionSource)
            .squircleSurface(
                color = MiuixTheme.colorScheme.surfaceContainer,
                cornerRadius = StripCornerRadius,
            )
            .squircleBorder(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.55f),
                cornerRadius = StripCornerRadius,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onClick()
                },
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (goal != null) Icons.Rounded.Flag else Icons.Rounded.TaskAlt,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = toneColor,
            )
            Spacer(modifier = Modifier.width(6.dp))
            MapleCrossfade(state = goal?.status, modifier = Modifier.weight(1f, fill = false)) { status ->
                Text(
                    text = status?.let { stripTitle(it) } ?: stringResource(R.string.goal_strip_plan),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = toneColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (goal != null && goal.status == AgentGoalStatus.ACTIVE && goal.continuationTurns > 0) {
                Text(
                    text = " · " + stringResource(R.string.goal_continuations, goal.continuationTurns),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (plan != null) {
                Text(
                    text = stringResource(R.string.goal_progress_short, plan.completedCount, plan.steps.size),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        val detail = plan?.currentStep?.text ?: goal?.objective
        if (!detail.isNullOrBlank()) {
            MapleCrossfade(state = detail) { text ->
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (plan != null) {
            PlanProgressBar(plan = plan, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
internal fun AgentGoalSheet(
    panel: GoalPanel?,
    conversationId: String?,
    tasks: ConversationTaskState,
    resumeSubmits: Boolean,
    onSubmitPrompt: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberMapleHaptics()
    val shownPanel = rememberLastNonNull(panel)
    val empty = tasks.goal == null && tasks.plan == null
    LaunchedEffect(panel, empty) {
        if (panel == GoalPanel.DETAILS && empty) onDismiss()
    }
    var actionError by remember { mutableStateOf<String?>(null) }
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    val editState = remember { TextFieldState() }
    val resumePrompt = stringResource(R.string.goal_resume_prompt)
    val failureFormat = stringResource(R.string.goal_action_failed)

    fun runAction(afterSuccess: () -> Unit = {}, action: (String) -> Unit) {
        val id = conversationId ?: return
        actionError = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action(id) }
                afterSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                haptics.reject()
                actionError = failureFormat.format(
                    failure.localizedMessage?.takeIf(String::isNotBlank) ?: failure.javaClass.simpleName,
                )
            }
        }
    }

    GlassBottomSheet(
        show = panel != null,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = LocalAppearanceSettings.current.progressiveBlurEnabled,
        title = stringResource(R.string.goal_sheet_title),
        onDismissRequest = {
            actionError = null
            onDismiss()
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = MapleDimens.CardContentPadding),
        ) {
            if (shownPanel == GoalPanel.MODES) {
                val settings by AgentBehaviorSettingsRepository.state.collectAsStateWithLifecycle()
                RunModeSection(
                    settings = settings,
                    onBehaviorModeChange = AgentBehaviorSettingsRepository::setBehaviorMode,
                    onTaskModeChange = AgentBehaviorSettingsRepository::setTaskMode,
                    onResourceModeChange = AgentBehaviorSettingsRepository::setResourceMode,
                )
                return@Column
            }
            val goal = tasks.goal
            // 收起动画期间沿用最后一次的内容，避免内容先消失再收起。
            val shownGoal = rememberLastNonNull(goal)
            MapleExpand(visible = goal != null) {
                shownGoal?.let { current ->
                    GoalSection(
                        goal = current,
                        resumeSubmits = resumeSubmits,
                        onPause = {
                            haptics.toggle(false)
                            runAction { ConversationTaskRepository.pauseGoal(context, it) }
                        },
                        onResume = {
                            haptics.toggle(true)
                            val submit = resumeSubmits
                            runAction(
                                afterSuccess = {
                                    if (submit) {
                                        onDismiss()
                                        onSubmitPrompt(resumePrompt)
                                    }
                                },
                            ) { ConversationTaskRepository.resumeGoal(context, it) }
                        },
                        onEdit = {
                            editState.setTextAndPlaceCursorAtEnd(current.objective)
                            showEditDialog = true
                        },
                        onClear = { showClearDialog = true },
                    )
                }
            }
            val plan = tasks.plan
            val shownPlan = rememberLastNonNull(plan)
            MapleExpand(visible = plan != null) {
                shownPlan?.let { current ->
                    PlanSection(
                        plan = current,
                        onClear = {
                            haptics.click()
                            runAction { ConversationTaskRepository.clearPlan(context, it) }
                        },
                    )
                }
            }
            MapleInlineError(
                message = actionError,
                modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
            )
        }
    }

    GlassDialog(
        show = showEditDialog,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.goal_edit_title),
        summary = stringResource(R.string.goal_edit_summary),
        onDismissRequest = { showEditDialog = false },
    ) {
        Column {
            GlassTextField(
                state = editState,
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8),
                label = stringResource(R.string.goal_edit_label),
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val edited = editState.text.toString().trim()
            DialogActions(
                confirmText = stringResource(R.string.goal_edit_save),
                confirmEnabled = edited.isNotEmpty() && edited != tasks.goal?.objective,
                onCancel = { showEditDialog = false },
                onConfirm = {
                    showEditDialog = false
                    haptics.confirm()
                    runAction { ConversationTaskRepository.editGoal(context, it, edited) }
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }

    GlassDialog(
        show = showClearDialog,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.goal_clear_title),
        summary = stringResource(R.string.goal_clear_summary),
        onDismissRequest = { showClearDialog = false },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.goal_clear_confirm),
            destructive = true,
            onCancel = { showClearDialog = false },
            onConfirm = {
                showClearDialog = false
                runAction { ConversationTaskRepository.clearGoal(context, it) }
            },
        )
    }
}

@Composable
internal fun RunModeSection(
    settings: AgentBehaviorSettings,
    onBehaviorModeChange: (AgentBehaviorMode) -> Unit,
    onTaskModeChange: (AgentTaskMode) -> Unit,
    onResourceModeChange: (AgentResourceMode) -> Unit,
) {
    SettingsGroupCard {
        SteppedSliderPreference(
            title = stringResource(R.string.maple_behavior_mode_title),
            labels = listOf(
                stringResource(R.string.maple_behavior_assistant),
                stringResource(R.string.maple_behavior_partner),
                stringResource(R.string.maple_behavior_autonomous),
            ),
            selectedIndex = settings.behaviorMode.ordinal,
            onSelectedIndexChange = { onBehaviorModeChange(AgentBehaviorMode.entries[it]) },
            showLabels = true,
            endActions = { TaskModeSwitch(settings.taskMode, onTaskModeChange) },
        )
        SteppedSliderPreference(
            title = stringResource(R.string.maple_resource_mode_title),
            labels = listOf(
                stringResource(R.string.maple_resource_economy),
                stringResource(R.string.maple_resource_daily),
                stringResource(R.string.maple_resource_unlimited),
            ),
            selectedIndex = settings.resourceMode.ordinal,
            onSelectedIndexChange = { onResourceModeChange(AgentResourceMode.entries[it]) },
            showLabels = true,
        )
    }
}

@Composable
private fun TaskModeSwitch(mode: AgentTaskMode, onModeChange: (AgentTaskMode) -> Unit) {
    val modes = AgentTaskMode.entries
    val colors = MiuixTheme.colorScheme
    val haptics = rememberMapleHaptics()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragMode by remember { mutableStateOf<AgentTaskMode?>(null) }
    val highlighted = dragMode ?: mode
    val position by animateMapleProgress(highlighted.ordinal.toFloat() / modes.lastIndex)
    val select by rememberUpdatedState { next: AgentTaskMode ->
        if (next != mode) {
            haptics.step()
            onModeChange(next)
        }
    }
    Box(
        modifier = Modifier
            .width(MapleDimens.Composer.TaskSwitchWidth)
            .height(MapleDimens.CommandRowHeight)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(MapleDimens.Composer.MinControlGap)
            .selectableGroup()
            .pointerInput(isRtl) {
                detectHorizontalDragGestures(
                    onDragCancel = { dragMode = null },
                    onDragEnd = {
                        dragMode?.let(select)
                        dragMode = null
                    },
                ) { change, _ ->
                    val index = (change.position.x * modes.size / size.width).toInt().coerceIn(0, modes.lastIndex)
                    dragMode = modes[if (isRtl) modes.lastIndex - index else index]
                }
            },
        contentAlignment = BiasAlignment(position * 2f - 1f, 0f),
    ) {
        Box(Modifier.fillMaxWidth(1f / modes.size).fillMaxHeight().background(colors.primary, CircleShape))
        Row(Modifier.fillMaxSize()) {
            modes.forEach { option ->
                val color by animateColorAsState(
                    if (option == highlighted) colors.onPrimary else colors.onSurfaceVariantSummary,
                    animationSpec = MapleMotion.fast(),
                    label = "taskModeLabel",
                )
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .selectable(selected = option == mode, role = Role.Tab) { select(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    val label = when (option) {
                        AgentTaskMode.PLAN -> R.string.maple_task_rules
                        AgentTaskMode.DEFAULT -> R.string.maple_task_default
                        AgentTaskMode.GOAL -> R.string.maple_task_goal
                    }
                    Text(
                        text = stringResource(label),
                        style = MiuixTheme.textStyles.body2,
                        color = color,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = MiuixTheme.textStyles.footnote2.fontSize,
                            maxFontSize = MiuixTheme.textStyles.body2.fontSize,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalSection(
    goal: AgentGoal,
    resumeSubmits: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEdit: () -> Unit,
    onClear: () -> Unit,
) {
    Column {
        SmallTitle(text = stringResource(R.string.goal_section_goal))
        SettingsGroupCard {
            BasicComponent(
                title = goal.objective,
                summary = goalSummary(goal),
                endActions = {
                    StatusText(
                        text = goalStatusLabel(goal.status),
                        tone = goalStatusTone(goal.status),
                        modifier = Modifier.padding(start = MapleDimens.IconEndPadding),
                    )
                },
            )
            MapleExpand(visible = goal.statusNote.isNotBlank()) {
                BasicComponent(
                    title = stringResource(R.string.goal_note_title),
                    summary = goal.statusNote,
                )
            }
            MapleExpand(
                visible = goal.acceptanceCriteria.isNotBlank() || goal.completedSummary.isNotBlank() ||
                    goal.openIssues.isNotBlank() || goal.nextStep.isNotBlank(),
            ) {
                if (goal.acceptanceCriteria.isNotBlank()) {
                    BasicComponent(
                        title = stringResource(R.string.maple_task_goal_acceptance),
                        summary = goal.acceptanceCriteria,
                    )
                }
                if (goal.completedSummary.isNotBlank()) {
                    BasicComponent(
                        title = stringResource(R.string.maple_task_goal_completed),
                        summary = goal.completedSummary,
                    )
                }
                if (goal.openIssues.isNotBlank()) {
                    BasicComponent(
                        title = stringResource(R.string.maple_task_goal_open_issues),
                        summary = goal.openIssues,
                    )
                }
                if (goal.nextStep.isNotBlank()) {
                    BasicComponent(
                        title = stringResource(R.string.maple_task_goal_next_step),
                        summary = goal.nextStep,
                    )
                }
            }
            when (goal.status) {
                AgentGoalStatus.ACTIVE -> MapleActionRow(
                    text = stringResource(R.string.goal_action_pause),
                    summary = stringResource(R.string.goal_action_pause_summary),
                    icon = Icons.Rounded.Pause,
                    onClick = onPause,
                )
                AgentGoalStatus.PAUSED, AgentGoalStatus.BLOCKED -> MapleActionRow(
                    text = stringResource(R.string.goal_action_resume),
                    summary = stringResource(
                        if (resumeSubmits) {
                            R.string.goal_action_resume_summary_idle
                        } else {
                            R.string.goal_action_resume_summary_running
                        },
                    ),
                    icon = Icons.Rounded.PlayArrow,
                    primary = true,
                    onClick = onResume,
                )
                AgentGoalStatus.COMPLETE -> Unit
            }
            MapleActionRow(
                text = stringResource(R.string.goal_action_edit),
                summary = if (goal.status == AgentGoalStatus.COMPLETE) {
                    stringResource(R.string.goal_action_edit_summary_complete)
                } else {
                    null
                },
                icon = Icons.Rounded.Edit,
                onClick = onEdit,
            )
            MapleActionRow(
                text = stringResource(R.string.goal_action_clear),
                icon = Icons.Rounded.DeleteOutline,
                destructive = true,
                onClick = onClear,
            )
        }
    }
}

@Composable
private fun PlanSection(
    plan: AgentTaskPlan,
    onClear: () -> Unit,
) {
    Column {
        SmallTitle(text = stringResource(R.string.goal_section_plan))
        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(
                    horizontal = MapleDimens.CardContentPadding,
                    vertical = 12.dp,
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.goal_plan_progress, plan.completedCount, plan.steps.size),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (plan.isFinished) {
                        StatusText(text = stringResource(R.string.goal_plan_finished), tone = MapleTone.Positive)
                    }
                }
                PlanProgressBar(plan = plan, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                if (plan.explanation.isNotBlank()) {
                    Text(
                        text = plan.explanation,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                plan.steps.forEachIndexed { index, step ->
                    PlanStepRow(
                        index = index,
                        text = step.text,
                        status = step.status,
                    )
                }
            }
            MapleActionRow(
                text = stringResource(R.string.goal_plan_clear),
                icon = Icons.Rounded.DeleteOutline,
                destructive = true,
                onClick = onClear,
            )
        }
    }
}

@Composable
private fun PlanStepRow(
    index: Int,
    text: String,
    status: AgentPlanStepStatus,
) {
    val label = stringResource(
        R.string.goal_plan_step_description,
        index + 1,
        text,
        stringResource(
            when (status) {
                AgentPlanStepStatus.PENDING -> R.string.goal_plan_step_pending
                AgentPlanStepStatus.IN_PROGRESS -> R.string.goal_plan_step_in_progress
                AgentPlanStepStatus.COMPLETED -> R.string.goal_plan_step_completed
            },
        ),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.Top,
    ) {
        MapleCrossfade(state = status) { shownStatus ->
            val (icon, tint) = planStepIcon(shownStatus)
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp),
                tint = tint,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (status == AgentPlanStepStatus.IN_PROGRESS) FontWeight.Medium else FontWeight.Normal,
            color = if (status == AgentPlanStepStatus.COMPLETED) {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            } else {
                MiuixTheme.colorScheme.onSurface
            },
        )
    }
}

/** 返回最近一次非空的值；只用于收起动画期间保留内容，不触发重组。 */
@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

@Composable
private fun PlanProgressBar(plan: AgentTaskPlan, modifier: Modifier = Modifier) {
    val target = if (plan.steps.isEmpty()) 0f else plan.completedCount.toFloat() / plan.steps.size
    val progress by animateMapleProgress(target)
    LinearProgressIndicator(progress = { progress }, modifier = modifier.fillMaxWidth())
}

@Composable
private fun planStepIcon(status: AgentPlanStepStatus): Pair<ImageVector, Color> = when (status) {
    AgentPlanStepStatus.COMPLETED -> Icons.Rounded.CheckCircle to MapleTone.Positive.color()
    AgentPlanStepStatus.IN_PROGRESS -> Icons.Rounded.Adjust to MapleTone.Accent.color()
    AgentPlanStepStatus.PENDING -> Icons.Rounded.RadioButtonUnchecked to MiuixTheme.colorScheme.onSurfaceVariantSummary
}

@Composable
private fun goalSummary(goal: AgentGoal): String {
    val turns = goal.continuationTurns
    return if (turns > 0) {
        stringResource(R.string.goal_continuations, turns)
    } else {
        stringResource(R.string.goal_summary_no_continuation)
    }
}

@Composable
private fun goalStatusLabel(status: AgentGoalStatus): String = stringResource(
    when (status) {
        AgentGoalStatus.ACTIVE -> R.string.goal_status_active
        AgentGoalStatus.PAUSED -> R.string.goal_status_paused
        AgentGoalStatus.BLOCKED -> R.string.goal_status_blocked
        AgentGoalStatus.COMPLETE -> R.string.goal_status_complete
    },
)

@Composable
private fun stripTitle(status: AgentGoalStatus): String = stringResource(
    when (status) {
        AgentGoalStatus.ACTIVE -> R.string.goal_strip_active
        AgentGoalStatus.PAUSED -> R.string.goal_strip_paused
        AgentGoalStatus.BLOCKED -> R.string.goal_strip_blocked
        AgentGoalStatus.COMPLETE -> R.string.goal_strip_complete
    },
)

private fun goalStatusTone(status: AgentGoalStatus): MapleTone = when (status) {
    AgentGoalStatus.ACTIVE -> MapleTone.Accent
    AgentGoalStatus.PAUSED -> MapleTone.Neutral
    AgentGoalStatus.BLOCKED -> MapleTone.Warning
    AgentGoalStatus.COMPLETE -> MapleTone.Positive
}

private val GoalButtonSize = 30.dp
private val GoalIconSize = 16.dp
private val StripCornerRadius = 16.dp
