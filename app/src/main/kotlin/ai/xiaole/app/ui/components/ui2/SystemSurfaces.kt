package ai.xiaole.app.ui.components.ui2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.xiaole.app.agent.runtime.AssistantSurfaceUi
import ai.xiaole.app.agent.runtime.FallbackBarUi
import ai.xiaole.app.agent.runtime.SurfaceText
import ai.xiaole.app.agent.runtime.asSurfaceFormatArgs
import ai.xiaole.app.agent.runtime.systemSurfaceStringRes
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import ai.xiaole.app.ui.app.Ui2Radius
import ai.xiaole.app.ui.app.Ui2Spacing
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * D12：通知不可用兜底条。独立应用内组件，不占 AppRoute；宿主（主页顶部/底栏徽标）
 * 只负责把它放到可见位置，投影与文案由 runtime 纯模型提供。
 */
@Composable
internal fun NotificationFallbackBar(
    state: FallbackBarUi,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.visible) return
    val tokens = LocalUi2ColorTokens.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Ui2Spacing.Sm),
        colors = CardDefaults.defaultColors(color = tokens.surface1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(Ui2Spacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui2Spacing.Xs),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.message.resolve(),
                    style = MiuixTheme.textStyles.body2,
                    color = tokens.textPrimary,
                )
                Text(
                    text = state.supporting.resolve(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = tokens.textSecondary,
                )
            }
            TextButton(
                text = state.actionLabel.resolve(),
                onClick = onAction,
            )
        }
    }
}

/**
 * S06：悬浮助手汇入的待决策行、当前任务行与权限健康。
 * 输入是已确认事实的投影；没有待决/任务时显示诚实空态，不伪造运行状态。
 */
@Composable
internal fun AssistantSystemSurface(
    state: AssistantSurfaceUi,
    onOpenDecision: (decisionId: String, conversationId: String?) -> Unit,
    onOpenTask: (taskId: String) -> Unit,
    onEnablePermission: (permission: ai.xiaole.app.agent.runtime.AssistantPermission) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUi2ColorTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Ui2Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Ui2Spacing.Xs),
    ) {
        state.feedback?.let { feedback ->
            Text(
                text = feedback.resolve(),
                style = MiuixTheme.textStyles.body2,
                color = tokens.textPrimary,
            )
        }
        if (state.pendingAvailable) {
            SurfaceSection(titleKey = ai.xiaole.app.agent.runtime.SystemSurfaceText.S06_PENDING_TITLE) {
                if (state.pendingDecisions.isEmpty()) {
                    EmptyRow(state.pendingEmpty)
                } else {
                    state.pendingDecisions.forEach { decision ->
                        SurfaceRow(
                            label = decision.actionScope,
                            actionLabel = stringResource(systemSurfaceStringRes(ai.xiaole.app.agent.runtime.SystemSurfaceText.S02_ACTION)),
                            onClick = { onOpenDecision(decision.decisionId, decision.conversationId) },
                        )
                    }
                }
            }
        }
        SurfaceSection(titleKey = ai.xiaole.app.agent.runtime.SystemSurfaceText.S06_CURRENT_TITLE) {
            if (state.currentTasks.isEmpty()) {
                EmptyRow(state.currentEmpty)
            } else {
                state.currentTasks.forEach { task ->
                    SurfaceRow(
                        label = task.label.resolve(),
                        trailing = task.status?.resolve(),
                        onClick = { onOpenTask(task.id) },
                    )
                }
            }
        }
        if (state.permissionRows.isNotEmpty()) {
            SurfaceSection(titleKey = ai.xiaole.app.agent.runtime.SystemSurfaceText.S06_PERMISSION_TITLE) {
                state.permissionRows.forEach { row ->
                    SurfaceRow(
                        label = "${row.label.resolve()} · ${row.detail.resolve()}",
                        actionLabel = row.actionLabel.resolve(),
                        onClick = { onEnablePermission(row.permission) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SurfaceSection(titleKey: String, content: @Composable () -> Unit) {
    val tokens = LocalUi2ColorTokens.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = tokens.surface1),
    ) {
        Column(
            modifier = Modifier.padding(Ui2Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(Ui2Spacing.Xs),
        ) {
            Text(
                text = stringResource(systemSurfaceStringRes(titleKey)),
                style = MiuixTheme.textStyles.headline1,
                color = tokens.textPrimary,
            )
            content()
        }
    }
}

@Composable
private fun EmptyRow(text: SurfaceText?) {
    val tokens = LocalUi2ColorTokens.current
    Text(
        text = text?.resolve().orEmpty(),
        style = MiuixTheme.textStyles.body2,
        color = tokens.textSecondary,
    )
}

@Composable
private fun SurfaceRow(
    label: String,
    onClick: () -> Unit,
    actionLabel: String? = null,
    trailing: String? = null,
) {
    val tokens = LocalUi2ColorTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui2Spacing.Xs),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body2,
            color = tokens.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        trailing?.let {
            Text(
                text = it,
                style = MiuixTheme.textStyles.footnote1,
                color = tokens.warning,
            )
        }
        if (actionLabel != null) {
            TextButton(text = actionLabel, onClick = onClick)
        } else {
            TextButton(text = "›", onClick = onClick)
        }
    }
}

@Composable
private fun SurfaceText.resolve(): String = when (this) {
    is SurfaceText.Literal -> value
    is SurfaceText.Resource -> stringResource(systemSurfaceStringRes(key), *args.asSurfaceFormatArgs())
}
