package ai.xiaole.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.app.LocalUi2ColorTokens
import ai.xiaole.app.ui.components.Ui2TypeScale
import ai.xiaole.app.ui.model.AgentHomeDashboardUiState
import ai.xiaole.app.ui.model.HomeAutonomyLabel
import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi
import ai.xiaole.app.ui.model.HomePresenceMode
import ai.xiaole.app.ui.model.HomeRunStatus
import ai.xiaole.app.ui.model.HomeRunUi
import ai.xiaole.app.ui.state.HomeDashboardProjection
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

/** P10 看板。所有动作经回调交给宿主；本屏不发送指令、不改写 Runtime 状态。 */
@Composable
internal fun AgentHomeDashboardScreen(
    state: AgentHomeDashboardUiState,
    onOpenAutonomy: () -> Unit,
    onOpenDecision: (HomeDecisionUi) -> Unit,
    onOpenDecisionQueue: () -> Unit,
    onDeferDecision: (String) -> Unit,
    onOpenRun: (String) -> Unit,
    onStopRun: (String) -> Unit,
    onStopAllRuns: (List<String>) -> Unit,
    onOpenCompletion: (HomeCompletionUi) -> Unit,
    onPrefillShortcut: (String) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenPermissionHealth: () -> Unit,
    onStartConversation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUi2ColorTokens.current
    var queue by remember {
        mutableStateOf(HomeDashboardProjection.orderDecisions(state.decisionQueue))
    }
    var expandedRuns by remember { mutableStateOf(false) }
    var confirmStopAll by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(state.decisionQueue) {
        queue = HomeDashboardProjection.reconcileDecisionQueue(queue, state.decisionQueue)
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "home_header") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = stringResource(R.string.ui2_home_title),
                        style = Ui2TypeScale.T2,
                        color = tokens.textPrimary,
                    )
                    TextButton(
                        text = autonomyLabel(state),
                        onClick = onOpenAutonomy,
                    )
                }
                PresenceOrb(
                    mode = state.presence.mode,
                    contentDescription = when (state.presence.mode) {
                        HomePresenceMode.IDLE -> stringResource(R.string.ui2_home_presence_idle)
                        HomePresenceMode.WORKING -> stringResource(R.string.ui2_home_presence_working, state.presence.activeCount)
                        HomePresenceMode.NEEDS_DECISION -> stringResource(R.string.ui2_home_presence_decision, state.presence.pendingDecisionCount)
                    },
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = when (state.presence.mode) {
                        HomePresenceMode.IDLE -> stringResource(R.string.ui2_home_presence_idle)
                        HomePresenceMode.WORKING -> stringResource(R.string.ui2_home_presence_working, state.presence.activeCount)
                        HomePresenceMode.NEEDS_DECISION -> stringResource(R.string.ui2_home_presence_decision, state.presence.pendingDecisionCount)
                    },
                    style = Ui2TypeScale.T1,
                    color = tokens.textPrimary,
                )
                TextButton(text = stringResource(R.string.ui2_home_start_chat), onClick = onStartConversation)
            }
        }
        if (state.backgroundRestriction != null) item(key = "background_restriction") {
            NoticeCard(state.backgroundRestriction, onOpenPermissionHealth)
        }
        if (state.notificationUnavailable && state.notificationActionAvailable) item(key = "notification_fallback") {
            NoticeCard(
                if (state.notificationDismissed) {
                    stringResource(R.string.ui2_system_d12_dismissed)
                } else {
                    stringResource(R.string.ui2_home_notification_unavailable)
                },
                onOpenNotificationSettings,
            )
        }
        if (queue.isNotEmpty()) item(key = "pending_decision") {
            SmallTitle(text = stringResource(R.string.ui2_home_decision_count, state.decisionQueue.size))
            DecisionCard(
                decision = queue.first(),
                onOpen = { onOpenDecision(queue.first()) },
                onLater = {
                    val head = queue.first()
                    onDeferDecision(head.decisionId)
                    queue = HomeDashboardProjection.deferHead(queue)
                },
                onOpenQueue = onOpenDecisionQueue,
            )
        }
        state.aggregate?.let { aggregate -> item(key = "aggregate") {
            SmallTitle(text = stringResource(R.string.ui2_home_active_count, aggregate.count))
            AggregateCard(
                aggregate = aggregate.runs,
                spotlight = aggregate.spotlight,
                onOpenRun = onOpenRun,
                onStopRun = onStopRun,
                onStopAll = { confirmStopAll = aggregate.runs.filter(HomeRunUi::canStop).map(HomeRunUi::runId) },
                expanded = expandedRuns,
                onExpand = { expandedRuns = !expandedRuns },
                stopAllConfirmation = confirmStopAll?.takeIf { it.isNotEmpty() },
                onConfirmStopAll = { ids -> onStopAllRuns(ids); confirmStopAll = null },
                onCancelStopAll = { confirmStopAll = null },
            )
        } }
        if (state.unreadCompletions.isNotEmpty()) item(key = "unread_completions") {
            SmallTitle(text = stringResource(R.string.ui2_home_unread_count, state.unreadCompletions.size))
            CompletionStack(state.unreadCompletions, onOpenCompletion)
        }
        if (state.shortcuts.isNotEmpty()) item(key = "shortcuts") {
            SmallTitle(text = stringResource(R.string.ui2_home_shortcuts))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.shortcuts.forEach { shortcut ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        onClick = { onPrefillShortcut(HomeDashboardProjection.prefillText(shortcut)) },
                    ) {
                        Text(shortcut.label, modifier = Modifier.fillMaxWidth().padding(16.dp), color = tokens.textPrimary)
                    }
                }
            }
        }
        if (state.aggregate == null && queue.isEmpty() && state.unreadCompletions.isEmpty()) item(key = "empty") {
            Text(
                text = stringResource(R.string.ui2_home_empty),
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                style = Ui2TypeScale.T3,
                color = tokens.textSecondary,
            )
        }
    }
}

@Composable
private fun PresenceOrb(mode: HomePresenceMode, contentDescription: String) {
    val tokens = LocalUi2ColorTokens.current
    Box(
        modifier = Modifier.size(120.dp).clip(CircleShape)
            .background(tokens.brand.copy(alpha = if (mode == HomePresenceMode.IDLE) .22f else .34f))
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(tokens.brand.copy(alpha = .85f)),
        )
    }
}

@Composable
private fun DecisionCard(
    decision: HomeDecisionUi,
    onOpen: () -> Unit,
    onLater: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val tokens = LocalUi2ColorTokens.current
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(decision.summary, style = Ui2TypeScale.T3, color = tokens.textPrimary)
            Text(decision.taskTitle, style = Ui2TypeScale.T4, color = tokens.textSecondary)
            decision.risk?.let { Text(stringResource(when (it) {
                ai.xiaole.app.ui.model.HomeRiskUi.LOW -> R.string.ui2_home_risk_low
                ai.xiaole.app.ui.model.HomeRiskUi.MEDIUM -> R.string.ui2_home_risk_medium
                ai.xiaole.app.ui.model.HomeRiskUi.HIGH -> R.string.ui2_home_risk_high
            }), style = Ui2TypeScale.T5, color = tokens.warning) }
            if (decision.reversible == false) Text(stringResource(R.string.ui2_home_irreversible), style = Ui2TypeScale.T5, color = tokens.danger)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = stringResource(R.string.ui2_home_decide), onClick = onOpen)
                TextButton(text = stringResource(R.string.ui2_home_later), onClick = onLater)
                TextButton(text = stringResource(R.string.ui2_home_view_all), onClick = onOpenQueue)
            }
        }
    }
}

@Composable
private fun AggregateCard(
    aggregate: List<HomeRunUi>,
    spotlight: HomeRunUi,
    onOpenRun: (String) -> Unit,
    onStopRun: (String) -> Unit,
    onStopAll: () -> Unit,
    expanded: Boolean,
    onExpand: () -> Unit,
    stopAllConfirmation: List<String>?,
    onConfirmStopAll: (List<String>) -> Unit,
    onCancelStopAll: () -> Unit,
) {
    val tokens = LocalUi2ColorTokens.current
    val stoppable = aggregate.filter(HomeRunUi::canStop)
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(spotlight.title, style = Ui2TypeScale.T3, color = tokens.textPrimary)
            Text(runStatusText(spotlight), style = Ui2TypeScale.T4, color = tokens.textSecondary)
            spotlight.completedSteps?.let { Text(stringResource(R.string.ui2_home_steps, it), style = Ui2TypeScale.T4, color = tokens.textSecondary) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = stringResource(R.string.ui2_home_view_tasks), onClick = onExpand)
                if (stoppable.isNotEmpty()) TextButton(
                    text = if (stoppable.size == 1) {
                        stringResource(R.string.ui2_home_stop)
                    } else {
                        stringResource(R.string.ui2_home_choose_stop, stoppable.size)
                    },
                    onClick = if (stoppable.size == 1) ({ onStopRun(stoppable.single().runId) }) else onExpand,
                )
            }
            if (expanded) {
                aggregate.forEach { run ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(text = run.title, onClick = { onOpenRun(run.runId) })
                        when {
                            run.stopping -> Text(stringResource(R.string.run_status_stopping), color = tokens.warning)
                            run.canStop -> TextButton(text = stringResource(R.string.ui2_home_stop), onClick = { onStopRun(run.runId) })
                        }
                    }
                }
                if (stoppable.size > 1) TextButton(text = stringResource(R.string.ui2_home_stop_all), onClick = onStopAll)
                stopAllConfirmation?.let { ids ->
                    Text(
                        text = stringResource(R.string.ui2_home_stop_all_message, ids.size),
                        style = Ui2TypeScale.T4,
                        color = tokens.warning,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(text = stringResource(R.string.ui2_home_stop_all), onClick = { onConfirmStopAll(ids) })
                        TextButton(text = stringResource(R.string.ui2_home_cancel), onClick = onCancelStopAll)
                    }
                }
            }
        }
    }
}

@Composable
private fun runStatusText(run: HomeRunUi): String {
    if (run.stopping) return stringResource(R.string.run_status_stopping)
    return stringResource(when (run.status) {
        HomeRunStatus.QUEUED -> R.string.run_status_queued
        HomeRunStatus.RUNNING -> R.string.run_status_running
        HomeRunStatus.AWAITING_DECISION -> R.string.run_status_awaiting_decision
        HomeRunStatus.AWAITING_PERMISSION -> R.string.run_status_awaiting_permission
        HomeRunStatus.PAUSED -> R.string.run_status_paused
        HomeRunStatus.RETRYING -> R.string.run_status_retrying
        HomeRunStatus.SUCCEEDED -> R.string.run_status_succeeded
        HomeRunStatus.PARTIAL -> R.string.run_status_partial
        HomeRunStatus.FAILED -> R.string.run_status_failed
        HomeRunStatus.CANCELLED -> R.string.run_status_cancelled
        HomeRunStatus.SKIPPED -> R.string.run_status_skipped
        HomeRunStatus.INTERRUPTED -> R.string.run_status_interrupted
        HomeRunStatus.UNKNOWN_RESULT -> R.string.run_status_unknown_result
    })
}

@Composable
private fun CompletionStack(completions: List<HomeCompletionUi>, onOpen: (HomeCompletionUi) -> Unit) {
    val tokens = LocalUi2ColorTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        completions.forEach { completion ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                onClick = { onOpen(completion) },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("• ${completion.title}", style = Ui2TypeScale.T3, color = tokens.textPrimary)
                    Text(completion.summary, style = Ui2TypeScale.T4, color = tokens.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(text: String, onClick: () -> Unit) {
    val tokens = LocalUi2ColorTokens.current
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), onClick = onClick) {
        Text(text, modifier = Modifier.padding(16.dp), color = tokens.warning)
    }
}

@Composable
private fun autonomyLabel(state: AgentHomeDashboardUiState): String {
    val label = HomeDashboardProjection.autonomyLabel(state.autonomy)
    return when (label) {
        HomeAutonomyLabel.EveryTime -> stringResource(R.string.ui2_home_autonomy_every_time)
        HomeAutonomyLabel.AllAutomatic -> stringResource(R.string.ui2_home_autonomy_all_auto)
        is HomeAutonomyLabel.Partial -> {
            val domainLabels = mutableListOf<String>()
            label.automaticDomains.forEach { domain ->
                domainLabels += stringResource(when (domain) {
                    ai.xiaole.app.ui.model.HomeDelegableDomain.LOCAL_FILES -> R.string.ui2_home_domain_local_files
                    ai.xiaole.app.ui.model.HomeDelegableDomain.SYSTEM_SETTINGS -> R.string.ui2_home_domain_system_settings
                    ai.xiaole.app.ui.model.HomeDelegableDomain.EXTERNAL_ACTIONS -> R.string.ui2_home_domain_external_actions
                    ai.xiaole.app.ui.model.HomeDelegableDomain.BACKGROUND_CONTROL -> R.string.ui2_home_domain_background_control
                })
            }
            val domains = domainLabels.joinToString("、")
            stringResource(R.string.ui2_home_autonomy_partial_detail, domains)
        }
    }
}
