package ai.xiaole.app.ui.screens.taskdetail

import ai.xiaole.app.ui.design.ToastKind
import ai.xiaole.app.ui.design.LumenToast
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskUiFormatting

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunner
import ai.xiaole.app.agent.scheduler.ScheduledTaskScheduleCalculator
import ai.xiaole.app.core.AppStrings
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.enabledModel
import ai.xiaole.app.data.repository.ProviderRepository
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.StatusIndicator
import ai.xiaole.app.ui.components.TopBarActionButton
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.ui.model.TaskDetailUiState
import ai.xiaole.app.ui.state.TaskInboxSource
import ai.xiaole.app.ui.state.UnknownResultAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.ui.components.decision.DecisionInlineCard
import ai.xiaole.app.ui.components.decision.toDecisionUiState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Edit
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TaskDetailScreen(
    sourceType: String = TaskInboxSource.SCHEDULED.sourceType,
    taskId: String,
    runId: String? = null,
    readOnly: Boolean = false,
    onNavigate: (AppRoute) -> Unit,
    detailState: TaskDetailUiState? = null,
    onRetryDetail: () -> Unit = {},
    onOpenDetailDecision: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    /** 任务详情内联裁决：(决策, 结果, 可选拒绝理由, 会话 id)。为 null 时退回“查看决策”按钮。 */
    onResolveDetailDecision: (
        (ai.xiaole.app.ui.components.decision.DecisionUiState, DecisionOutcome, String?, String?) -> Unit
    )? = null,
    onOpenConversation: (String?, String, String) -> Unit = { _, _, _ -> },
    onOpenRun: (ScheduledTaskRun, ScheduledTask, Boolean) -> Unit,
    onOpenDecision: (ScheduledTaskRun) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val selectedDetailState = detailState ?: TaskDetailUiState.Loading
    val isScheduledTask = sourceType == TaskInboxSource.SCHEDULED.sourceType
    val showScheduledControls = isScheduledTask && !readOnly
    val task by remember(context, taskId, showScheduledControls) {
        if (showScheduledControls) ScheduledTaskRepository.observeTask(taskId, context)
        else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val runs by remember(context, taskId, showScheduledControls) {
        if (showScheduledControls) ScheduledTaskRepository.observeRuns(taskId, limit = 50, context = context)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTaskIds by ScheduledTaskRunner.activeTaskIds.collectAsStateWithLifecycle()
    val providers by remember(showScheduledControls) {
        if (showScheduledControls) ProviderRepository.providersFlow()
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val receipts by androidx.compose.runtime.produceState(
        initialValue = emptyList<AgentActionReceipt>(),
        taskId,
    ) {
        value = withContext(Dispatchers.IO) {
            AgentActionReceiptStore.list(context, taskId = taskId, limit = 5)
        }
    }
    var stopRequested by remember(taskId) { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showClearMemoConfirm by remember { mutableStateOf(false) }
    var rerunReceipts by remember { mutableStateOf<List<AgentActionReceipt>?>(null) }

    val isRunning = taskId in activeTaskIds
    LaunchedEffect(taskId, isRunning) { if (!isRunning) stopRequested = false }
    val currentTask = task
    val latestUnknownRun = runs.firstOrNull { it.status == ScheduledTaskRunStatus.UNKNOWN_RESULT }
    val nowMs = System.currentTimeMillis()

    val onResolveUnknown: (UnknownResultAction) -> Unit = onResolveUnknown@{ action ->
        val runId = latestUnknownRun?.id ?: return@onResolveUnknown
        scope.launch {
            withContext(Dispatchers.IO) {
                ScheduledTaskRepository.resolveUnknownResult(runId, action, context = context)
            }
            if (action == UnknownResultAction.STILL_UNKNOWN) {
                LumenToast.show(context, R.string.ui2_unknown_still_waiting, ToastKind.Info)
            }
        }
    }

    val customModelId = currentTask?.modelId?.takeIf { it.isNotBlank() }
    val resolvedModel = remember(providers, customModelId) {
        customModelId?.let { providers.enabledModel(it) }
    }
    val modelDisplay = when {
        customModelId == null -> stringResource(R.string.scheduled_model_follow_default)
        resolvedModel != null -> "${resolvedModel.provider.name} / ${resolvedModel.model.displayName}"
        else -> stringResource(R.string.scheduled_model_unavailable_fallback)
    }

    fun startManualRun() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                ScheduledTaskRunner.triggerManualRun(context, taskId)
            }
            when (res) {
                ScheduledTaskRunner.ManualTriggerResult.Started ->
                    LumenToast.show(context, R.string.scheduled_toast_manual_started, ToastKind.Info)
                ScheduledTaskRunner.ManualTriggerResult.AlreadyRunning ->
                    LumenToast.show(context, R.string.scheduled_toast_already_running, ToastKind.Info)
                ScheduledTaskRunner.ManualTriggerResult.RequiresReview ->
                    LumenToast.show(context, R.string.ui2_unknown_title, ToastKind.Info)
                ScheduledTaskRunner.ManualTriggerResult.NotFound ->
                    LumenToast.show(context, R.string.scheduled_toast_task_not_found, ToastKind.Error)
            }
        }
    }

    val onRunOrStop: () -> Unit = {
        if (isRunning) {
            stopRequested = true
            ScheduledTaskRunner.cancelRunningTask(context, taskId)
            LumenToast.show(context, R.string.scheduled_toast_stopping, ToastKind.Info)
        } else {
            scope.launch {
                val receipts = withContext(Dispatchers.IO) {
                    AgentActionReceiptStore.list(context = context, taskId = taskId, limit = 5)
                        .filter {
                            it.domain == ai.xiaole.app.autonomy.AutonomyDomain.EXTERNAL_ACTIONS ||
                                it.domain == ai.xiaole.app.autonomy.AutonomyDomain.PAYMENTS ||
                                !it.reversible
                        }
                }
                if (receipts.isEmpty()) startManualRun() else rerunReceipts = receipts
            }
        }
    }

    val onToggleEnabled: (Boolean) -> Unit = { enabled ->
        scope.launch {
            withContext(Dispatchers.IO) {
                ScheduledTaskRepository.setEnabled(taskId, enabled, context = context)
            }
        }
    }

    val onConfirmDelete: () -> Unit = {
        showDeleteConfirm = false
        scope.launch {
            ScheduledTaskRunner.cancelRunningTask(context, taskId)
            withContext(Dispatchers.IO) {
                ScheduledTaskRepository.deleteTask(taskId, rescheduleAlarm = true, context = context)
            }
            onBack()
        }
    }

    val onConfirmClearMemo: () -> Unit = {
        showClearMemoConfirm = false
        scope.launch {
            withContext(Dispatchers.IO) {
                ScheduledTaskRepository.updateMemo(taskId, "", context = context)
            }
            LumenToast.show(context, R.string.scheduled_toast_memo_cleared, ToastKind.Info)
        }
    }

    val title = currentTask?.name?.ifBlank { stringResource(R.string.route_scheduled_task_detail) }
        ?: stringResource(R.string.route_scheduled_task_detail)

    val pageTitle = if (isScheduledTask) {
        title
    } else {
        (selectedDetailState as? TaskDetailUiState.Ready)?.detail?.title?.ifBlank { taskId } ?: taskId
    }

    ScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        actions = {
            if (showScheduledControls && currentTask != null) {
                TopBarActionButton(
                    icon = MiuixIcons.Glass.Edit,
                    contentDescription = stringResource(R.string.route_scheduled_task_edit),
                    onClick = { onNavigate(AppRoute.ScheduledTaskEditor(taskId = taskId)) },
                )
            }
        },
    ) {
        if (!showScheduledControls) {
            item(key = "source_detail_header") {
                SmallTitle(text = pageTitle)
            }
            when (selectedDetailState) {
                TaskDetailUiState.Loading -> item(key = "source_detail_loading") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(size = 24.dp)
                        Text(
                            text = stringResource(R.string.ui2_taskdetail_loading),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                TaskDetailUiState.Missing -> item(key = "source_detail_missing") {
                    LumenEmptyCard(
                        title = stringResource(R.string.scheduled_detail_missing),
                        action = { TextButton(text = stringResource(R.string.action_retry), onClick = onRetryDetail) },
                    )
                }
                TaskDetailUiState.Unavailable -> item(key = "source_detail_unavailable") {
                    LumenEmptyCard(
                        title = stringResource(R.string.ui2_taskdetail_source_unavailable),
                        action = { TextButton(text = stringResource(R.string.action_retry), onClick = onRetryDetail) },
                    )
                }
                is TaskDetailUiState.Ready -> {
                    val detail = selectedDetailState.detail
                    item(key = "source_detail_status") {
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    StatusIndicator(status = detail.status, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = ScheduledTaskUiFormatting.statusLabel(detail.status, runningNow = false),
                                        color = MiuixTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Text(
                                    text = ScheduledTaskUiFormatting.formatTimestamp(detail.createdAt, System.currentTimeMillis()),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = 12.sp,
                                )
                                if (detail.summary.isNotBlank()) {
                                    Text(text = detail.summary, color = MiuixTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    detail.pendingDecision?.let { decision ->
                        item(key = "source_detail_decision") {
                            val fullDecision by androidx.compose.runtime.produceState<ai.xiaole.app.ui.components.decision.DecisionUiState?>(
                                initialValue = null,
                                decision.decisionId,
                                decision.runId,
                            ) {
                                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
                                        .pendingDecisionCheckpoint(context, decision.runId)
                                        ?.decision
                                        ?.takeIf { it.decisionId == decision.decisionId }
                                        ?.toDecisionUiState()
                                }
                            }
                            var rejectReason by androidx.compose.runtime.saveable.rememberSaveable(decision.decisionId) {
                                androidx.compose.runtime.mutableStateOf("")
                            }
                            val openSheet = {
                                onOpenDetailDecision(
                                    decision.decisionId,
                                    decision.taskId,
                                    decision.runId,
                                    decision.conversationId,
                                )
                            }
                            val inline = fullDecision
                            if (inline != null && onResolveDetailDecision != null && !readOnly) {
                                DecisionInlineCard(
                                    decision = inline,
                                    onAllow = {
                                        onResolveDetailDecision(inline, DecisionOutcome.ALLOW, null, decision.conversationId)
                                    },
                                    onReject = {
                                        onResolveDetailDecision(
                                            inline,
                                            DecisionOutcome.REJECT,
                                            rejectReason,
                                            decision.conversationId,
                                        )
                                    },
                                    onShowRationaleAndAlternatives = openSheet,
                                    onModifyInstruction = openSheet,
                                    rejectReason = rejectReason,
                                    onRejectReasonChange = { rejectReason = it },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            } else Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(decision.actionScope, color = MiuixTheme.colorScheme.onSurface)
                                    TextButton(
                                        text = stringResource(R.string.ui2_taskdetail_review_decision),
                                        onClick = {
                                            onOpenDetailDecision(
                                                decision.decisionId,
                                                decision.taskId,
                                                decision.runId,
                                                decision.conversationId,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (detail.timeline.isNotEmpty()) {
                        item(key = "source_detail_timeline_title") {
                            SmallTitle(text = stringResource(R.string.ui2_taskdetail_timeline))
                        }
                        itemsIndexed(detail.timeline, key = { _, entry -> entry.runId }) { _, entry ->
                            BasicComponent(
                                modifier = Modifier.animateItem(),
                                startAction = {
                                    StatusIndicator(
                                        status = entry.status,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                title = ScheduledTaskUiFormatting.statusLabel(entry.status, runningNow = false),
                                summary = buildString {
                                    append(ScheduledTaskUiFormatting.formatTimestamp(entry.createdAt, System.currentTimeMillis()))
                                    if (entry.summary.isNotBlank()) append(" · ").append(entry.summary)
                                },
                            )
                        }
                    }
                    if (detail.receipts.isNotEmpty()) {
                        item(key = "source_detail_receipts_title") {
                            SmallTitle(text = stringResource(R.string.ui2_receipts_title))
                        }
                        itemsIndexed(detail.receipts, key = { _, receipt -> receipt.id }) { _, receipt ->
                            BasicComponent(
                                modifier = Modifier.animateItem(),
                                title = receipt.summary.ifBlank { receipt.toolName },
                                summary = buildString {
                                    append(ScheduledTaskUiFormatting.formatTimestamp(receipt.createdAt, System.currentTimeMillis()))
                                    append(" · ")
                                    append(stringResource(receipt.domain.labelResource()))
                                    append(" · ")
                                    append(stringResource(receipt.risk.labelResource()))
                                    receipt.target?.let { append(" · ").append(it) }
                                    if (!receipt.reversible) {
                                        append(" · ").append(stringResource(R.string.ui2_receipts_irreversible))
                                    }
                                },
                            )
                        }
                    }
                    if (detail.acknowledgeRuntimeResult) {
                        item(key = "result_ack_note") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.ui2_taskdetail_result_saved),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                if (detail.archiveSource != null && detail.conversationId != null) {
                                    TextButton(
                                        text = stringResource(R.string.ui2_taskdetail_open_conversation),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        onClick = {
                                            onOpenConversation(detail.archiveSource, detail.conversationId, detail.runId)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            return@ScaffoldPage
        }
        if (currentTask == null) {
            item(key = "missing") {
                Text(
                    text = stringResource(R.string.scheduled_detail_missing),
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(24.dp),
                )
            }
        } else {
            item(key = "hero") {
                TaskControlCard(
                    task = currentTask,
                    isRunning = isRunning,
                    stopping = stopRequested && isRunning,
                    nowMs = nowMs,
                    resultUnknown = latestUnknownRun != null,
                    latestRun = runs.firstOrNull(),
                    onRunOrStop = onRunOrStop,
                    onToggleEnabled = onToggleEnabled,
                    onShareReport = {
                        shareTaskReport(context, buildTaskReportMarkdown(currentTask, runs, nowMs))
                    },
                )
            }
            runs.firstOrNull { it.pendingDecisionId != null }?.let { waitingRun ->
                item(key = "pending_decision_${waitingRun.id}") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ui2_taskdetail_decision_count, 1),
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = waitingRun.summary.ifBlank { stringResource(R.string.ui2_decision_waiting) },
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = stringResource(R.string.ui2_taskdetail_review_decision),
                                onClick = { onOpenDecision(waitingRun) },
                            )
                        }
                    }
                }
            }
            if (receipts.isNotEmpty()) {
                item(key = "action_receipts") {
                    SmallTitle(text = stringResource(R.string.ui2_receipts_title))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        receipts.forEach { receipt ->
                            val irreversibleLabel = stringResource(R.string.ui2_receipts_irreversible)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = receipt.summary.ifBlank { receipt.toolName },
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = buildString {
                                            append(ScheduledTaskUiFormatting.formatTimestamp(receipt.createdAt, nowMs))
                                            if (!receipt.reversible) {
                                                append(" · ")
                                                append(irreversibleLabel)
                                            }
                                        },
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            latestUnknownRun?.let { unknownRun ->
                item(key = "unknown_result_${unknownRun.id}") {
                    UnknownResultCard(run = unknownRun, onResolve = onResolveUnknown)
                }
            }
            item(key = "prompt_section") {
                SmallTitle(text = stringResource(R.string.scheduled_detail_section_config))
            }
            item(key = "prompt_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = currentTask.prompt,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                R.string.scheduled_detail_model_meta,
                                modelDisplay,
                                ScheduledTaskUiFormatting.deliveryBadge(currentTask.deliveryMode),
                                stringResource(
                                    if (currentTask.showRunningNotification) {
                                        R.string.scheduled_progress_badge_show_full
                                    } else {
                                        R.string.scheduled_progress_badge_silent
                                    },
                                ),
                            ),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = stringResource(
                                R.string.scheduled_detail_capabilities_meta,
                                buildCapabilitiesSummary(currentTask),
                            ),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (currentTask.memo.isNotBlank()) {
                item(key = "memo_section") {
                    SmallTitle(text = stringResource(R.string.scheduled_detail_memo_title))
                }
                item(key = "memo_card") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = currentTask.memo,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(
                                text = stringResource(R.string.scheduled_action_clear_memo),
                                onClick = { showClearMemoConfirm = true },
                            )
                        }
                    }
                }
            }
            item(key = "history_section") {
                SmallTitle(text = stringResource(R.string.scheduled_detail_section_timeline))
            }
            if (runs.isEmpty()) {
                item(key = "history_empty") {
                    Text(
                        text = stringResource(R.string.scheduled_detail_timeline_empty),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            } else {
                itemsIndexed(items = runs, key = { _, run -> run.id }) { _, run ->
                    val runIsLive = isRunning && run.status == ScheduledTaskRunStatus.RUNNING
                    RunTimelineItem(
                        run = run,
                        isLive = runIsLive,
                        nowMs = nowMs,
                        onOpenConversation = {
                            onOpenRun(run, currentTask, runIsLive)
                        },
                    )
                }
            }
            item(key = "danger_zone") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.scheduled_action_delete_task),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(
                            textColor = MiuixTheme.colorScheme.error,
                        ),
                        onClick = { showDeleteConfirm = true },
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.scheduled_action_delete_task),
            summary = stringResource(
                R.string.scheduled_delete_dialog_message,
                currentTask?.name.orEmpty(),
            ),
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { showDeleteConfirm = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.action_delete),
                destructive = true,
                onCancel = { showDeleteConfirm = false },
                onConfirm = onConfirmDelete,
            )
        }
    }
    if (showClearMemoConfirm) {
        GlassDialog(
            show = true,
            title = stringResource(R.string.scheduled_clear_memo_dialog_title),
            summary = stringResource(R.string.scheduled_clear_memo_dialog_message),
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { showClearMemoConfirm = false },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.scheduled_action_clear),
                destructive = true,
                onCancel = { showClearMemoConfirm = false },
                onConfirm = onConfirmClearMemo,
            )
        }
    }
    rerunReceipts?.let { receipts ->
        GlassDialog(
            show = true,
            title = stringResource(R.string.ui2_rerun_receipts_title),
            summary = buildString {
                append(stringResource(R.string.ui2_rerun_receipts_message, receipts.size))
                receipts.forEach { receipt ->
                    append('\n')
                    append("• ")
                    append(receipt.summary.take(160))
                    append(" · ")
                    append(ScheduledTaskUiFormatting.formatTimestamp(receipt.createdAt, nowMs))
                }
                append('\n')
                append(stringResource(R.string.ui2_rerun_receipts_note))
            },
            backdrop = currentGlassOverlayBackdrop(),
            onDismissRequest = { rerunReceipts = null },
        ) {
            LumenDialogActions(
                confirmText = stringResource(R.string.ui2_rerun_receipts_confirm),
                destructive = true,
                onCancel = { rerunReceipts = null },
                onConfirm = {
                    rerunReceipts = null
                    startManualRun()
                },
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun AutonomyDomain.labelResource(): Int = when (this) {
    AutonomyDomain.NETWORK -> R.string.ui2_autonomy_domain_network
    AutonomyDomain.LOCAL_FILES -> R.string.ui2_autonomy_domain_files
    AutonomyDomain.SYSTEM_SETTINGS -> R.string.ui2_autonomy_domain_settings
    AutonomyDomain.EXTERNAL_ACTIONS -> R.string.ui2_autonomy_domain_external
    AutonomyDomain.PAYMENTS -> R.string.ui2_autonomy_domain_payments
    AutonomyDomain.BACKGROUND_CONTROL -> R.string.ui2_autonomy_domain_background
}

@androidx.compose.runtime.Composable
private fun ai.xiaole.app.autonomy.ActionRisk.labelResource(): Int = when (this) {
    ai.xiaole.app.autonomy.ActionRisk.LOW -> R.string.risk_level_low
    ai.xiaole.app.autonomy.ActionRisk.MEDIUM -> R.string.risk_level_medium
    ai.xiaole.app.autonomy.ActionRisk.HIGH -> R.string.risk_level_high
}

@Composable
private fun UnknownResultCard(
    run: ScheduledTaskRun,
    onResolve: (UnknownResultAction) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.ui2_unknown_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.ui2_unknown_explanation),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            SmallTitle(text = stringResource(R.string.ui2_unknown_last_action))
            Text(
                text = run.summary.ifBlank { stringResource(R.string.ui2_unknown_no_receipt) },
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
            TextButton(
                text = stringResource(R.string.ui2_unknown_confirm_not_executed),
                onClick = { onResolve(UnknownResultAction.CONFIRM_NOT_EXECUTED) },
            )
            TextButton(
                text = stringResource(R.string.ui2_unknown_confirm_executed),
                onClick = { onResolve(UnknownResultAction.CONFIRM_EXECUTED) },
            )
            TextButton(
                text = stringResource(R.string.ui2_unknown_still_unknown),
                onClick = { onResolve(UnknownResultAction.STILL_UNKNOWN) },
            )
        }
    }
}

@Composable
private fun TaskControlCard(
    task: ScheduledTask,
    isRunning: Boolean,
    stopping: Boolean,
    nowMs: Long,
    resultUnknown: Boolean,
    latestRun: ScheduledTaskRun?,
    onRunOrStop: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onShareReport: () -> Unit,
) {
    val scheduleText = ScheduledTaskScheduleCalculator.describeSchedule(task.schedule)
    val nextText = if (task.enabled && task.nextRunAt != null) {
        stringResource(
            R.string.scheduled_next_run_prefix,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(task.nextRunAt, nowMs),
        )
    } else if (!task.autoDisabledReason.isNullOrBlank()) {
        task.autoDisabledReason
    } else {
        stringResource(R.string.scheduled_status_currently_paused)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val heroStatus = if (isRunning) ScheduledTaskRunStatus.RUNNING else latestRun?.status
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatusIndicator(status = heroStatus, size = 18.dp)
                Text(
                    text = ScheduledTaskUiFormatting.statusLabel(heroStatus, runningNow = isRunning),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
            latestRun?.takeIf { !isRunning }?.let { run ->
                val meta = listOf(
                    ScheduledTaskUiFormatting.formatTimestamp(run.finishedAt ?: run.startedAt, nowMs),
                    ScheduledTaskUiFormatting.formatDuration(run.durationMs),
                ).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(text = meta, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (run.summary.isNotBlank()) {
                    Text(
                        text = run.summary,
                        fontSize = 14.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = scheduleText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = nextText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (!resultUnknown) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    text = when {
                        stopping -> stringResource(R.string.run_status_stopping)
                        isRunning -> stringResource(R.string.scheduled_action_stop)
                        else -> stringResource(R.string.scheduled_action_run_now)
                    },
                    enabled = !stopping,
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (isRunning) {
                        ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.textButtonColorsPrimary()
                    },
                    onClick = onRunOrStop,
                )
            }
            if (!isRunning && latestRun != null && latestRun.status != ScheduledTaskRunStatus.RUNNING) {
                TextButton(
                    text = stringResource(R.string.task_share_report),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onShareReport,
                )
            }
        }
        SwitchPreference(
            title = stringResource(R.string.scheduled_detail_enable_schedule_title),
            summary = stringResource(
                if (task.enabled) {
                    R.string.scheduled_detail_enable_schedule_on_summary
                } else {
                    R.string.scheduled_detail_enable_schedule_off_summary
                },
            ),
            checked = task.enabled,
            onCheckedChange = onToggleEnabled,
        )
    }
}

@Composable
private fun RunTimelineItem(
    run: ScheduledTaskRun,
    isLive: Boolean,
    nowMs: Long,
    onOpenConversation: () -> Unit,
) {
    val canOpen = !run.archiveConversationKey.isNullOrBlank() &&
        (isLive || (run.status != ScheduledTaskRunStatus.RUNNING && run.status != ScheduledTaskRunStatus.SKIPPED))
    val dotColor = ScheduledTaskUiFormatting.statusDotColor(
        status = run.status,
        runningNow = isLive,
        autoDisabled = false,
    )
    val headline = buildString {
        append(ScheduledTaskUiFormatting.statusLabel(run.status, runningNow = isLive))
        append(" · ")
        append(ScheduledTaskUiFormatting.triggerSourceLabel(run.triggerSource))
        val dur = ScheduledTaskUiFormatting.formatDuration(run.durationMs)
        if (dur.isNotEmpty()) append(" · ").append(dur)
    }
    val timeText = ScheduledTaskUiFormatting.formatTimestamp(run.startedAt, nowMs)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        BasicComponent(
            onClick = if (canOpen) onOpenConversation else null,
            title = headline,
            summary = run.summary.ifBlank {
                when {
                    isLive -> stringResource(R.string.scheduled_timeline_tap_live)
                    canOpen -> stringResource(R.string.scheduled_timeline_tap_conversation)
                    else -> ""
                }
            },
            startAction = {
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            },
            endActions = {
                Text(
                    text = timeText,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
        )
    }
}

@Composable
private fun buildCapabilitiesSummary(task: ScheduledTask): String {
    val caps = task.capabilities
    val list = buildList {
        if (caps.browserTools) add(stringResource(R.string.scheduled_cap_short_browser))
        if (caps.deviceReadTools) add(stringResource(R.string.scheduled_cap_device_read_title))
        if (caps.deviceActionTools) add(stringResource(R.string.scheduled_cap_device_action_title))
        if (caps.terminalTools) add(stringResource(R.string.scheduled_cap_short_terminal))
        if (caps.mcpTools) add("MCP")
        if (caps.guiTools) add(stringResource(R.string.scheduled_cap_short_gui))
    }
    return if (list.isEmpty()) stringResource(R.string.scheduled_cap_none) else list.joinToString(" · ")
}

internal fun buildTaskReportMarkdown(
    task: ScheduledTask,
    runs: List<ScheduledTaskRun>,
    nowMs: Long,
): String = buildString {
    append("# ").append(task.name.ifBlank { task.id }).append("\n\n")
    append(ScheduledTaskScheduleCalculator.describeSchedule(task.schedule)).append("\n\n")
    runs.firstOrNull()?.let { latest ->
        append("## ").append(AppStrings.get(R.string.task_report_latest_run, "最近一次运行")).append("\n\n")
        append("- ").append(ScheduledTaskUiFormatting.statusLabel(latest.status, runningNow = false))
        append(" · ").append(ScheduledTaskUiFormatting.formatTimestamp(latest.finishedAt ?: latest.startedAt, nowMs))
        ScheduledTaskUiFormatting.formatDuration(latest.durationMs).takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        append("\n\n")
        if (latest.summary.isNotBlank()) append(latest.summary.trim()).append("\n\n")
    }
    val history = runs.drop(1).take(10)
    if (history.isNotEmpty()) {
        append("## ").append(AppStrings.get(R.string.task_report_timeline, "运行记录")).append("\n\n")
        history.forEach { run ->
            append("- ").append(ScheduledTaskUiFormatting.formatTimestamp(run.startedAt, nowMs))
            append(" · ").append(ScheduledTaskUiFormatting.statusLabel(run.status, runningNow = false))
            run.summary.lineSequence().firstOrNull { it.isNotBlank() }?.let { append(" — ").append(it.trim().take(80)) }
            append("\n")
        }
    }
}.trimEnd()

private fun shareTaskReport(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.task_share_report))
        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { context.startActivity(chooser) }
}
