package io.github.luy.xiaoleai.ui.screens.tasks

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.goal.AgentGoal
import io.github.luy.xiaoleai.agent.goal.AgentGoalStatus
import io.github.luy.xiaoleai.agent.goal.AgentPlanStepStatus
import io.github.luy.xiaoleai.data.repository.ConversationTaskRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 任务详情：目标与进度、计划步骤，以及暂停/恢复/清除与回到对话；只有计划的会话也能查看。 */
@Composable
internal fun GoalTaskDetailScreen(
    conversationId: String,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val context = LocalContext.current
    val state by remember(conversationId) { ConversationTaskRepository.observe(context, conversationId) }
        .collectAsStateWithLifecycle(initialValue = null)
    var showClearGoal by remember { mutableStateOf(false) }
    var showClearPlan by remember { mutableStateOf(false) }

    ScaffoldPage(
        title = stringResource(R.string.maple_task_detail_title),
        onBack = onBack,
    ) {
        val current = state
        val goal = current?.goal
        val plan = current?.plan
        when {
            current == null -> item(key = "task_detail_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_task_loading))
            }
            goal == null && plan == null -> item(key = "task_detail_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_task_no_task_title),
                    summary = stringResource(R.string.maple_task_no_task_summary),
                )
            }
            else -> {
                item(key = "task_detail_device") {
                    BasicComponent(
                        title = stringResource(
                            R.string.maple_task_execution_device,
                            current.executionDeviceName?.takeIf { it.isNotBlank() }
                                ?: current.executionDeviceId?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.maple_task_device_unknown),
                        ),
                    )
                }
                if (goal != null) {
                    item(key = "task_detail_goal") {
                        GoalHeader(goal)
                    }
                }
                if (plan != null && plan.steps.isNotEmpty()) {
                    settingsGroup(key = "task_detail_plan", titleRes = R.string.maple_task_plan_title) {
                        if (plan.explanation.isNotBlank()) {
                            BasicComponent(
                                title = stringResource(R.string.maple_task_plan_explanation),
                                summary = plan.explanation,
                            )
                        }
                        plan.steps.forEach { step ->
                            BasicComponent(
                                title = step.text,
                                summary = stepStatusLabel(step.status),
                            )
                        }
                    }
                }
                settingsGroup(key = "task_detail_actions") {
                    if (goal != null) {
                        when (goal.status) {
                            AgentGoalStatus.ACTIVE -> MapleArrowPreference(
                                title = stringResource(R.string.maple_task_pause),
                                onClick = {
                                    ConversationTaskRepository.pauseGoal(context, conversationId)
                                    Toast.makeText(context, R.string.maple_task_paused_toast, Toast.LENGTH_SHORT).show()
                                },
                            )
                            AgentGoalStatus.PAUSED, AgentGoalStatus.BLOCKED -> MapleArrowPreference(
                                title = stringResource(R.string.maple_task_resume),
                                onClick = {
                                    ConversationTaskRepository.resumeGoal(context, conversationId)
                                    Toast.makeText(context, R.string.maple_task_resumed_toast, Toast.LENGTH_SHORT).show()
                                },
                            )
                            AgentGoalStatus.COMPLETE -> Unit
                        }
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_task_clear),
                            onClick = { showClearGoal = true },
                        )
                    } else if (plan != null) {
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_task_clear_plan),
                            onClick = { showClearPlan = true },
                        )
                    }
                    MapleArrowPreference(
                        title = stringResource(R.string.maple_task_continue_conversation),
                        onClick = { onOpenConversation(conversationId) },
                    )
                }
            }
        }
    }

    val goal = state?.goal
    if (showClearGoal && goal != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_task_clear_confirm_title),
            summary = stringResource(R.string.maple_task_clear_confirm_body),
            onDismissRequest = { showClearGoal = false },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_task_clear),
                cancelText = stringResource(R.string.maple_work_close),
                destructive = true,
                onConfirm = {
                    ConversationTaskRepository.clearGoal(context, conversationId)
                    showClearGoal = false
                    Toast.makeText(context, R.string.maple_task_cleared_toast, Toast.LENGTH_SHORT).show()
                },
                onCancel = { showClearGoal = false },
            )
        }
    }

    if (showClearPlan) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_task_clear_plan_confirm_title),
            summary = stringResource(R.string.maple_task_clear_plan_confirm_body),
            onDismissRequest = { showClearPlan = false },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_task_clear_plan),
                cancelText = stringResource(R.string.maple_work_close),
                destructive = true,
                onConfirm = {
                    ConversationTaskRepository.clearPlan(context, conversationId)
                    showClearPlan = false
                    Toast.makeText(context, R.string.maple_task_plan_cleared_toast, Toast.LENGTH_SHORT).show()
                },
                onCancel = { showClearPlan = false },
            )
        }
    }
}

@Composable
private fun GoalHeader(goal: AgentGoal) {
    Column(
        modifier = Modifier.padding(
            horizontal = MapleDimens.PageHorizontal,
            vertical = MapleDimens.PageTopSpacing,
        ),
    ) {
        Text(text = goal.objective, style = MiuixTheme.textStyles.body1)
        Text(
            text = statusLabel(goal.status),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (goal.statusNote.isNotBlank()) {
            Text(
                text = goal.statusNote,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (goal.acceptanceCriteria.isNotBlank()) {
            GoalField(stringResource(R.string.maple_task_goal_acceptance), goal.acceptanceCriteria)
        }
        if (goal.completedSummary.isNotBlank()) {
            GoalField(stringResource(R.string.maple_task_goal_completed), goal.completedSummary)
        }
        if (goal.openIssues.isNotBlank()) {
            GoalField(stringResource(R.string.maple_task_goal_open_issues), goal.openIssues)
        }
        if (goal.nextStep.isNotBlank()) {
            GoalField(stringResource(R.string.maple_task_goal_next_step), goal.nextStep)
        }
    }
}

@Composable
private fun GoalField(label: String, text: String) {
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote1,
        modifier = Modifier.padding(top = MapleDimens.PageTopSpacing),
    )
    Text(text = text, style = MiuixTheme.textStyles.body2)
}

@Composable
private fun statusLabel(status: AgentGoalStatus): String = when (status) {
    AgentGoalStatus.ACTIVE -> stringResource(R.string.maple_task_section_active)
    AgentGoalStatus.PAUSED, AgentGoalStatus.BLOCKED -> stringResource(R.string.maple_task_section_attention)
    AgentGoalStatus.COMPLETE -> stringResource(R.string.maple_task_status_complete)
}

@Composable
private fun stepStatusLabel(status: AgentPlanStepStatus): String = when (status) {
    AgentPlanStepStatus.PENDING -> stringResource(R.string.maple_task_step_pending)
    AgentPlanStepStatus.IN_PROGRESS -> stringResource(R.string.maple_task_step_in_progress)
    AgentPlanStepStatus.COMPLETED -> stringResource(R.string.maple_task_step_completed)
}
