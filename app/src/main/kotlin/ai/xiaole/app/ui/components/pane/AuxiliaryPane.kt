package ai.xiaole.app.ui.components.pane

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunner
import ai.xiaole.app.agent.subagent.SubagentProfile
import ai.xiaole.app.config.Prefs
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.SubagentSettings
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import ai.xiaole.app.ui.components.StatusIndicator
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.components.destructiveActionColors
import ai.xiaole.app.ui.design.LumenSegmented
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenSwitch
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskUiFormatting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 右侧辅助栏（§13 宽屏规范，Expanded 模式 ≥840dp）。
 *
 * 展示内容：
 * - 工作过程（agent execution timeline）
 * - 任务详情（task details）
 * - 子代理（sub-agents）
 * - 来源（sources/references）
 */
@Composable
internal fun AuxiliaryPane(
    width: Dp,
    content: AuxiliaryContent?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val containerColor = conversationPaneContainerColor()

    // Tab 索引：0=工作过程, 1=任务详情, 2=子代理, 3=来源
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // 根据传入的 content 自动切换 Tab
    val autoTab = when (content) {
        is AuxiliaryContent.Process -> 0
        is AuxiliaryContent.TaskDetail -> 1
        is AuxiliaryContent.Subagents -> 2
        is AuxiliaryContent.Sources -> 3
        null -> selectedTab
    }
    LaunchedEffect(content) {
        if (content != null) selectedTab = autoTab
    }

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(containerColor),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Tab 切换栏
            LumenSegmented(
                items = listOf(
                    stringResource(R.string.auxiliary_tab_process),
                    stringResource(R.string.auxiliary_tab_task),
                    stringResource(R.string.auxiliary_tab_subagents),
                    stringResource(R.string.auxiliary_tab_sources),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            )

            // 内容区域
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    0 -> ProcessPanel(
                        taskId = (content as? AuxiliaryContent.Process)?.taskId,
                        context = context,
                    )
                    1 -> TaskDetailPanel(
                        content = content as? AuxiliaryContent.TaskDetail,
                        context = context,
                    )
                    2 -> SubagentsPanel(context = context)
                    3 -> SourcesPanel(
                        conversationId = (content as? AuxiliaryContent.Sources)?.conversationId,
                        context = context,
                    )
                }
            }
        }
    }
}

/**
 * 工作过程面板：显示 AgentActionReceipt 列表。
 */
@Composable
private fun ProcessPanel(
    taskId: String?,
    context: Context,
) {
    var isLoading by remember { mutableStateOf(true) }
    val receipts by produceState(
        initialValue = emptyList<AgentActionReceipt>(),
        taskId,
    ) {
        isLoading = true
        value = withContext(Dispatchers.IO) {
            AgentActionReceiptStore.list(context, taskId = taskId, limit = 20)
        }
        isLoading = false
    }
    val nowMs = System.currentTimeMillis()

    if (isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            top.yukonga.miuix.kmp.basic.CircularProgressIndicator(size = 32.dp)
        }
    } else if (receipts.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.auxiliary_process_empty),
                style = LumenType.Body1,
                color = Lumen.colors.label2,
                textAlign = TextAlign.Center,
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = LumenSpace.X8),
        ) {
            SmallTitle(
                text = stringResource(R.string.ui2_receipts_title),
                modifier = Modifier.padding(horizontal = LumenSpace.X12),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                receipts.forEach { receipt ->
                    val irreversibleLabel = stringResource(R.string.ui2_receipts_irreversible)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LumenSpace.X12),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = receipt.summary.ifBlank { receipt.toolName },
                                fontSize = 14.sp,
                                color = Lumen.colors.label1,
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
                                color = Lumen.colors.label2,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 任务详情面板：显示任务配置、运行历史。
 */
@Composable
private fun TaskDetailPanel(
    content: AuxiliaryContent.TaskDetail?,
    context: Context,
) {
    val taskId = content?.taskId
    if (taskId == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.auxiliary_task_no_selection),
                style = LumenType.Body1,
                color = Lumen.colors.label2,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    // 加载任务数据
    val task by remember(context, taskId) {
        ScheduledTaskRepository.observeTask(taskId, context)
    }.collectAsStateWithLifecycle(initialValue = null)

    val runs by remember(context, taskId) {
        ScheduledTaskRepository.observeRuns(taskId, limit = 10, context = context)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val activeTaskIds by ScheduledTaskRunner.activeTaskIds.collectAsStateWithLifecycle()
    val isRunning = taskId in activeTaskIds
    val nowMs = System.currentTimeMillis()
    val scope = rememberCoroutineScope()

    val currentTask = task
    if (currentTask == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.auxiliary_task_not_found),
                style = LumenType.Body1,
                color = Lumen.colors.label2,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = LumenSpace.X8),
    ) {
        // 任务标题
        Text(
            text = currentTask.name.ifBlank { taskId },
            style = LumenType.Title2,
            color = Lumen.colors.label1,
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        )

        // 任务状态和控制按钮（简化版）
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(LumenSpace.X16),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val latestRun = runs.firstOrNull()
                val heroStatus = if (isRunning) ScheduledTaskRunStatus.RUNNING else latestRun?.status
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatusIndicator(status = heroStatus, size = 18.dp)
                    Text(
                        text = ScheduledTaskUiFormatting.statusLabel(heroStatus, runningNow = isRunning),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Lumen.colors.label1,
                    )
                }

                latestRun?.let { run ->
                    if (run.summary.isNotBlank()) {
                        Text(
                            text = run.summary,
                            fontSize = 14.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            color = Lumen.colors.label1,
                        )
                    }
                }

                // 运行/停止按钮
                TextButton(
                    text = if (isRunning) {
                        stringResource(R.string.scheduled_action_stop)
                    } else {
                        stringResource(R.string.scheduled_action_run_now)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (isRunning) {
                        destructiveActionColors()
                    } else {
                        ButtonDefaults.textButtonColorsPrimary()
                    },
                    onClick = {
                        if (isRunning) {
                            ScheduledTaskRunner.cancelRunningTask(context, taskId)
                        } else {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ScheduledTaskRunner.triggerManualRun(context, taskId)
                                }
                            }
                        }
                    },
                )
            }
        }

        // 运行历史
        if (runs.isNotEmpty()) {
            SmallTitle(
                text = stringResource(R.string.scheduled_detail_section_timeline),
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            )
            runs.take(5).forEach { run ->
                TaskRunHistoryItem(run = run, isLive = isRunning && run.status == ScheduledTaskRunStatus.RUNNING, nowMs = nowMs)
            }
        }
    }
}

/**
 * 子代理面板：显示子代理配置。
 */
@Composable
private fun SubagentsPanel(context: Context) {
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val defaultEnabled = Prefs.Keys.BOOLEAN_DEFAULTS.getValue(Prefs.Keys.AGENT_SUBAGENT_ENABLED)
    val subagentEnabled by remember(agentPrefs) {
        mutableStateOf(agentPrefs?.getBoolean(Prefs.Keys.AGENT_SUBAGENT_ENABLED, defaultEnabled) ?: defaultEnabled)
    }

    val subagentSettings by RuntimeConfigRepository.subagentSettingsFlow().collectAsStateWithLifecycle(initialValue = SubagentSettings())
    val scope = rememberCoroutineScope()

    val onToggleSubagent: (Boolean) -> Unit = { checked ->
        val targetPrefs = agentPrefs
        if (targetPrefs != null && targetPrefs.edit().putBoolean(Prefs.Keys.AGENT_SUBAGENT_ENABLED, checked).commit()) {
            Prefs.reconcileAgentPreferences(XiaoleApp.serviceInstance)
            scope.launch {
                RuntimeConfigRepository.syncToRemotePreferences(XiaoleApp.serviceInstance)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = LumenSpace.X8),
    ) {
        // 总开关
        SmallTitle(
            text = stringResource(R.string.subagent_settings_group_general),
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(LumenSpace.X16)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.subagent_settings_enable),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Lumen.colors.label1,
                    )
                    LumenSwitch(
                        checked = subagentEnabled,
                        onCheckedChange = onToggleSubagent,
                        enabled = agentPrefs != null,
                    )
                }
                Text(
                    text = stringResource(R.string.auxiliary_subagent_summary,
                        if (subagentEnabled) stringResource(R.string.auxiliary_enabled) else stringResource(R.string.auxiliary_disabled)
                    ),
                    fontSize = 12.sp,
                    color = Lumen.colors.label2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // 内置profiles
        SmallTitle(
            text = stringResource(R.string.subagent_settings_group_builtin),
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SubagentProfile.BUILTIN_PROFILES.forEachIndexed { index, profile ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Lumen.colors.separator)
                                .padding(horizontal = LumenSpace.X16),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(LumenSpace.X16),
                    ) {
                        Text(
                            text = profile.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Lumen.colors.label1,
                        )
                        Text(
                            text = profile.summaryRes?.let { stringResource(it) } ?: profile.summary,
                            fontSize = 12.sp,
                            color = Lumen.colors.label2,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 来源面板：显示引用来源。
 */
@Composable
private fun SourcesPanel(
    conversationId: String?,
    context: Context,
) {
    // TODO: 实现Citations数据加载
    // 当前显示占位UI，待后续批次实现完整功能

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = LumenSpace.X8),
    ) {
        SmallTitle(
            text = stringResource(R.string.auxiliary_sources_title),
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LumenSpace.X16),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.auxiliary_sources_placeholder_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Lumen.colors.label1,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.auxiliary_sources_placeholder_message),
                    fontSize = 12.sp,
                    color = Lumen.colors.label2,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // 示例来源类型说明
        SmallTitle(
            text = stringResource(R.string.auxiliary_sources_planned_features),
            modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        )

        listOf(
            R.string.auxiliary_sources_feature_web to R.string.auxiliary_sources_feature_web_desc,
            R.string.auxiliary_sources_feature_docs to R.string.auxiliary_sources_feature_docs_desc,
            R.string.auxiliary_sources_feature_code to R.string.auxiliary_sources_feature_code_desc,
        ).forEach { (titleRes, descRes) ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(LumenSpace.X16),
                ) {
                    Text(
                        text = stringResource(titleRes),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Lumen.colors.label1,
                    )
                    Text(
                        text = stringResource(descRes),
                        fontSize = 12.sp,
                        color = Lumen.colors.label2,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * 任务运行历史条目（简化版）。
 */
@Composable
private fun TaskRunHistoryItem(
    run: ScheduledTaskRun,
    isLive: Boolean,
    nowMs: Long,
) {
    val dotColor = ScheduledTaskUiFormatting.statusDotColor(
        status = run.status,
        runningNow = isLive,
        autoDisabled = false,
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LumenSpace.X12, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LumenSpace.X16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ScheduledTaskUiFormatting.statusLabel(run.status, runningNow = isLive),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Lumen.colors.label1,
                )
                if (run.summary.isNotBlank()) {
                    Text(
                        text = run.summary,
                        fontSize = 12.sp,
                        color = Lumen.colors.label2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = ScheduledTaskUiFormatting.formatTimestamp(run.startedAt, nowMs),
                fontSize = 12.sp,
                color = Lumen.colors.label2,
            )
        }
    }
}
