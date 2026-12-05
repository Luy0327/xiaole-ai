package ai.xiaole.app.agent.runtime

import ai.xiaole.app.R

/**
 * UI 2.0 系统表面的纯投影（design_draft §6.3 S02/S05/S06/D12）。
 *
 * 这里不持有 Android 资源、通知对象或运行态单例：调用方把已经持久化/已确认的事实
 * 投影成文案键与停止动作。文案键只在渲染边界解析为当前语言，避免测试与通知层各自
 * 硬编码一套中文。所有“停止中”都来自执行端显式状态，投影本身从不宣称“已停止”。
 */
internal sealed interface SurfaceText {
    data class Resource(val key: String, val args: List<String> = emptyList()) : SurfaceText
    data class Literal(val value: String) : SurfaceText
}

internal object SystemSurfaceText {    // 复用浮层既有状态文案，避免 S05 与胶囊出现两套措辞。
    const val OVERLAY_REASONING = "overlay_reasoning"
    const val OVERLAY_STOPPING = "overlay_stopping"

    const val S02_TITLE = "ui2_system_s02_title"
    const val S02_ACTION = "ui2_system_s02_action"
    const val S02_RISK_NOTICE = "ui2_system_s02_risk_notice"
    const val S02_CHANNEL = "ui2_system_s02_channel"
    const val S02_CHANNEL_DESC = "ui2_system_s02_channel_desc"

    const val S05_TITLE_SINGLE = "ui2_system_s05_title_single"
    const val S05_TITLE_MULTI = "ui2_system_s05_title_multi"
    const val S05_TITLE_STOPPING = "ui2_system_s05_title_stopping"
    const val S05_SUMMARY_SINGLE = "ui2_system_s05_summary_single"
    const val S05_SUMMARY_MULTI = "ui2_system_s05_summary_multi"
    const val S05_SUMMARY_STOPPING = "ui2_system_s05_summary_stopping"
    const val S05_RUN_RUNNING = "ui2_system_s05_run_running"
    const val S05_RUN_GENERIC = "ui2_system_s05_run_generic"
    const val S05_STOPPING = "ui2_system_s05_stopping"
    const val S05_STOPPED = "ui2_system_s05_stopped"
    const val S05_STOP_RUN = "ui2_system_s05_stop_run"
    const val S05_STOP_ALL = "ui2_system_s05_stop_all"
    const val S05_IMPACT = "ui2_system_s05_impact"
    const val S05_IMPACT_PARTIAL = "ui2_system_s05_impact_partial"

    const val D12_DENIED = "ui2_system_d12_denied"
    const val D12_DISMISSED = "ui2_system_d12_dismissed"
    const val D12_ACTION_ENABLE = "ui2_system_d12_action_enable"
    const val D12_ACTION_OPEN = "ui2_system_d12_action_open"
    const val D12_RETAINED = "ui2_system_d12_retained"

    const val S06_PENDING_TITLE = "ui2_system_s06_pending_title"
    const val S06_PENDING_EMPTY = "ui2_system_s06_pending_empty"
    const val S06_CURRENT_TITLE = "ui2_system_s06_current_title"
    const val S06_CURRENT_EMPTY = "ui2_system_s06_current_empty"
    const val S06_PERMISSION_TITLE = "ui2_system_s06_permission_title"
    const val S06_PERMISSION_OVERLAY = "ui2_system_s06_permission_overlay"
    const val S06_PERMISSION_MIC = "ui2_system_s06_permission_mic"
    const val S06_PERMISSION_NOTIFICATIONS = "ui2_system_s06_permission_notifications"
    const val S06_PERMISSION_MISSING = "ui2_system_s06_permission_missing"
    const val S06_ACTION_ENABLE = "ui2_system_s06_action_enable"
    const val S06_SENDING = "ui2_system_s06_sending"
    const val S06_CREATED = "ui2_system_s06_created"
    const val S06_WAITING = "ui2_system_s06_waiting"
    const val S06_FAILED = "ui2_system_s06_failed"
}

/** 文案键到资源的唯一映射；纯投影测试只断言键，渲染层负责当前语言。 */
internal fun systemSurfaceStringRes(key: String): Int = when (key) {
    SystemSurfaceText.OVERLAY_REASONING -> R.string.overlay_reasoning
    SystemSurfaceText.OVERLAY_STOPPING -> R.string.overlay_stopping
    SystemSurfaceText.S02_TITLE -> R.string.ui2_system_s02_title
    SystemSurfaceText.S02_ACTION -> R.string.ui2_system_s02_action
    SystemSurfaceText.S02_RISK_NOTICE -> R.string.ui2_system_s02_risk_notice
    SystemSurfaceText.S02_CHANNEL -> R.string.ui2_system_s02_channel
    SystemSurfaceText.S02_CHANNEL_DESC -> R.string.ui2_system_s02_channel_desc
    SystemSurfaceText.S05_TITLE_SINGLE -> R.string.ui2_system_s05_title_single
    SystemSurfaceText.S05_TITLE_MULTI -> R.string.ui2_system_s05_title_multi
    SystemSurfaceText.S05_TITLE_STOPPING -> R.string.ui2_system_s05_title_stopping
    SystemSurfaceText.S05_SUMMARY_SINGLE -> R.string.ui2_system_s05_summary_single
    SystemSurfaceText.S05_SUMMARY_MULTI -> R.string.ui2_system_s05_summary_multi
    SystemSurfaceText.S05_SUMMARY_STOPPING -> R.string.ui2_system_s05_summary_stopping
    SystemSurfaceText.S05_RUN_RUNNING -> R.string.ui2_system_s05_run_running
    SystemSurfaceText.S05_RUN_GENERIC -> R.string.ui2_system_s05_run_generic
    SystemSurfaceText.S05_STOPPING -> R.string.ui2_system_s05_stopping
    SystemSurfaceText.S05_STOPPED -> R.string.ui2_system_s05_stopped
    SystemSurfaceText.S05_STOP_RUN -> R.string.ui2_system_s05_stop_run
    SystemSurfaceText.S05_STOP_ALL -> R.string.ui2_system_s05_stop_all
    SystemSurfaceText.S05_IMPACT -> R.string.ui2_system_s05_impact
    SystemSurfaceText.S05_IMPACT_PARTIAL -> R.string.ui2_system_s05_impact_partial
    SystemSurfaceText.D12_DENIED -> R.string.ui2_system_d12_denied
    SystemSurfaceText.D12_DISMISSED -> R.string.ui2_system_d12_dismissed
    SystemSurfaceText.D12_ACTION_ENABLE -> R.string.ui2_system_d12_action_enable
    SystemSurfaceText.D12_ACTION_OPEN -> R.string.ui2_system_d12_action_open
    SystemSurfaceText.D12_RETAINED -> R.string.ui2_system_d12_retained
    SystemSurfaceText.S06_PENDING_TITLE -> R.string.ui2_system_s06_pending_title
    SystemSurfaceText.S06_PENDING_EMPTY -> R.string.ui2_system_s06_pending_empty
    SystemSurfaceText.S06_CURRENT_TITLE -> R.string.ui2_system_s06_current_title
    SystemSurfaceText.S06_CURRENT_EMPTY -> R.string.ui2_system_s06_current_empty
    SystemSurfaceText.S06_PERMISSION_TITLE -> R.string.ui2_system_s06_permission_title
    SystemSurfaceText.S06_PERMISSION_OVERLAY -> R.string.ui2_system_s06_permission_overlay
    SystemSurfaceText.S06_PERMISSION_MIC -> R.string.ui2_system_s06_permission_mic
    SystemSurfaceText.S06_PERMISSION_NOTIFICATIONS -> R.string.ui2_system_s06_permission_notifications
    SystemSurfaceText.S06_PERMISSION_MISSING -> R.string.ui2_system_s06_permission_missing
    SystemSurfaceText.S06_ACTION_ENABLE -> R.string.ui2_system_s06_action_enable
    SystemSurfaceText.S06_SENDING -> R.string.ui2_system_s06_sending
    SystemSurfaceText.S06_CREATED -> R.string.ui2_system_s06_created
    SystemSurfaceText.S06_WAITING -> R.string.ui2_system_s06_waiting
    SystemSurfaceText.S06_FAILED -> R.string.ui2_system_s06_failed
    else -> error("Unknown UI 2.0 system surface string key: $key")
}

/** 占位参数在投影里保持字符串；数字参数按 %d 渲染，其余按 %s。 */
internal fun List<String>.asSurfaceFormatArgs(): Array<Any> = map { it.toIntOrNull() ?: it }.toTypedArray()

// ── S02 待确认通知 ───────────────────────────────────────────────────

internal enum class DecisionRisk { STANDARD, PAYMENT, IRREVERSIBLE }

internal enum class DecisionDestination { CONVERSATION, SCHEDULED_TASK, APP_HOME }

internal data class PendingDecisionNotice(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val actionScope: String,
    val risk: DecisionRisk = DecisionRisk.STANDARD,
    val conversationId: String? = null,
    val destination: DecisionDestination = when {
        !conversationId.isNullOrBlank() -> DecisionDestination.CONVERSATION
        taskId.isNotBlank() -> DecisionDestination.SCHEDULED_TASK
        else -> DecisionDestination.APP_HOME
    },
)

internal data class DecisionNotificationUi(
    val decisionId: String,
    val taskId: String,
    val conversationId: String?,
    val destination: DecisionDestination,
    val title: SurfaceText,
    val body: SurfaceText,
    val actionLabel: SurfaceText,
    val riskNotice: SurfaceText?,
    /** 通知永远不提供“允许/通过”；任何裁决都必须回到应用内逐次确认。 */
    val requiresInAppConfirmation: Boolean,
)

internal object DecisionNotificationProjection {
    fun project(notice: PendingDecisionNotice): DecisionNotificationUi = DecisionNotificationUi(
        decisionId = notice.decisionId,
        taskId = notice.taskId,
        conversationId = notice.conversationId,
        destination = notice.destination,
        title = SurfaceText.Resource(SystemSurfaceText.S02_TITLE),
        body = SurfaceText.Literal(notice.actionScope.trim()),
        actionLabel = SurfaceText.Resource(SystemSurfaceText.S02_ACTION),
        riskNotice = when (notice.risk) {
            DecisionRisk.STANDARD -> null
            DecisionRisk.PAYMENT,
            DecisionRisk.IRREVERSIBLE,
            -> SurfaceText.Resource(SystemSurfaceText.S02_RISK_NOTICE)
        },
        requiresInAppConfirmation = true,
    )
}

internal data class DecisionNotificationPlan(
    val publish: List<PendingDecisionNotice>,
    val cancelIds: List<String>,
)

/**
 * 同一 decisionId 的相同内容只发布一次；裁决后取消。
 * 通知层在系统拒绝通知时仍保留本台账，由 D12/应用内队列承担可发现性。
 */
internal class DecisionNotificationLedger {
    private val activeSignatures = LinkedHashMap<String, String>()

    @Synchronized
    fun reconcile(notices: List<PendingDecisionNotice>): DecisionNotificationPlan {
        val next = LinkedHashMap<String, String>()
        val publish = mutableListOf<PendingDecisionNotice>()
        notices.forEach { notice ->
            val signature = signature(notice)
            next[notice.decisionId] = signature
            if (activeSignatures[notice.decisionId] != signature) publish += notice
        }
        val cancelIds = activeSignatures.keys.filterNot(next::containsKey)
        activeSignatures.clear()
        activeSignatures.putAll(next)
        return DecisionNotificationPlan(publish = publish, cancelIds = cancelIds)
    }

    @Synchronized
    fun forget(decisionIds: Collection<String>) {
        decisionIds.forEach(activeSignatures::remove)
    }

    private fun signature(notice: PendingDecisionNotice): String = listOf(
        notice.taskId,
        notice.runId,
        notice.actionScope,
        notice.risk.name,
        notice.conversationId.orEmpty(),
        notice.destination.name,
    ).joinToString("\u0000")
}

// ── S05 常驻聚合 ─────────────────────────────────────────────────────

internal data class BusyRun(
    val id: String,
    val label: String? = null,
    val statusLabel: SurfaceText? = null,
    val isStopping: Boolean = false,
)

internal data class BusyRunRow(
    val id: String,
    val label: SurfaceText,
    val status: SurfaceText,
)

internal data class BusyStopAction(
    val id: String,
    val label: SurfaceText,
)

internal data class BusyAggregateUi(
    val total: Int,
    val isStopping: Boolean,
    val title: SurfaceText,
    val summary: SurfaceText,
    val rows: List<BusyRunRow>,
    val stopActions: List<BusyStopAction>,
    val stopAll: BusyStopAction?,
    val impact: SurfaceText?,
) {
    companion object {
        fun from(runs: List<BusyRun>): BusyAggregateUi? {
            if (runs.isEmpty()) return null
            val total = runs.size
            val allStopping = runs.all { it.isStopping }
            val stoppable = runs.filterNot { it.isStopping }
            val rows = runs.mapIndexed { index, run ->
                BusyRunRow(
                    id = run.id,
                    label = run.label?.trim()?.takeIf(String::isNotEmpty)
                        ?.let(SurfaceText::Literal)
                        ?: SurfaceText.Resource(SystemSurfaceText.S05_RUN_GENERIC, listOf((index + 1).toString())),
                    status = when {
                        run.isStopping -> SurfaceText.Resource(SystemSurfaceText.S05_STOPPING)
                        run.statusLabel != null -> run.statusLabel
                        else -> SurfaceText.Resource(SystemSurfaceText.S05_RUN_RUNNING)
                    },
                )
            }
            val stopActions = stoppable.map { run ->
                BusyStopAction(run.id, SurfaceText.Resource(SystemSurfaceText.S05_STOP_RUN))
            }
            if (total == 1) {
                val only = runs.single()
                val stopping = only.isStopping
                return BusyAggregateUi(
                    total = 1,
                    isStopping = stopping,
                    title = if (stopping) {
                        SurfaceText.Resource(SystemSurfaceText.OVERLAY_STOPPING)
                    } else {
                        only.statusLabel ?: SurfaceText.Resource(SystemSurfaceText.S05_TITLE_SINGLE)
                    },
                    summary = if (stopping) {
                        SurfaceText.Resource(SystemSurfaceText.S05_SUMMARY_STOPPING)
                    } else {
                        SurfaceText.Resource(SystemSurfaceText.S05_SUMMARY_SINGLE)
                    },
                    rows = rows,
                    stopActions = stopActions,
                    stopAll = null,
                    impact = null,
                )
            }
            return BusyAggregateUi(
                total = total,
                isStopping = allStopping,
                title = if (allStopping) {
                    SurfaceText.Resource(SystemSurfaceText.S05_TITLE_STOPPING, listOf(total.toString()))
                } else {
                    SurfaceText.Resource(SystemSurfaceText.S05_TITLE_MULTI, listOf(total.toString()))
                },
                summary = if (allStopping) {
                    SurfaceText.Resource(SystemSurfaceText.S05_SUMMARY_STOPPING)
                } else {
                    SurfaceText.Resource(SystemSurfaceText.S05_SUMMARY_MULTI, listOf(total.toString()))
                },
                rows = rows,
                stopActions = stopActions,
                stopAll = stoppable.takeIf { it.isNotEmpty() }?.let {
                    BusyStopAction(
                        id = STOP_ALL_ID,
                        label = SurfaceText.Resource(SystemSurfaceText.S05_STOP_ALL, listOf(it.size.toString())),
                    )
                },
                impact = when {
                    allStopping -> null
                    runs.any { it.isStopping } -> SurfaceText.Resource(
                        SystemSurfaceText.S05_IMPACT_PARTIAL,
                        listOf(total.toString(), runs.count { it.isStopping }.toString()),
                    )
                    else -> SurfaceText.Resource(SystemSurfaceText.S05_IMPACT, listOf(total.toString()))
                },
            )
        }

        const val STOP_ALL_ID = "stop-all"
    }
}

// ── D12 通知不可用兜底条 ─────────────────────────────────────────────

internal enum class FallbackAction { OPEN_NOTIFICATION_SETTINGS, OPEN_APP }

internal data class FallbackBarUi(
    val visible: Boolean,
    val message: SurfaceText,
    val actionLabel: SurfaceText,
    val action: FallbackAction,
    val supporting: SurfaceText,
)

internal object NotificationFallbackProjection {
    fun project(
        notificationsEnabled: Boolean,
        executionActive: Boolean,
        s05Dismissed: Boolean,
    ): FallbackBarUi {
        val denied = executionActive && !notificationsEnabled
        val dismissed = executionActive && notificationsEnabled && s05Dismissed
        return FallbackBarUi(
            visible = denied || dismissed,
            message = if (denied) {
                SurfaceText.Resource(SystemSurfaceText.D12_DENIED)
            } else {
                SurfaceText.Resource(SystemSurfaceText.D12_DISMISSED)
            },
            actionLabel = if (denied) {
                SurfaceText.Resource(SystemSurfaceText.D12_ACTION_ENABLE)
            } else {
                SurfaceText.Resource(SystemSurfaceText.D12_ACTION_OPEN)
            },
            action = if (denied) FallbackAction.OPEN_NOTIFICATION_SETTINGS else FallbackAction.OPEN_APP,
            supporting = SurfaceText.Resource(SystemSurfaceText.D12_RETAINED),
        )
    }
}

// ── S06 悬浮助手汇入 ─────────────────────────────────────────────────

internal data class AssistantPendingDecision(
    val decisionId: String,
    val conversationId: String?,
    val destination: DecisionDestination,
    val actionScope: String,
)

internal data class AssistantTask(
    val id: String,
    val title: String,
    val stopping: Boolean = false,
)

internal data class AssistantTaskRow(
    val id: String,
    val label: SurfaceText,
    val status: SurfaceText?,
)

internal enum class AssistantPermission { OVERLAY, MICROPHONE, NOTIFICATIONS }

internal data class AssistantPermissionRow(
    val permission: AssistantPermission,
    val label: SurfaceText,
    val detail: SurfaceText,
    val actionLabel: SurfaceText,
)

internal data class AssistantPermissionHealth(
    val overlayGranted: Boolean = true,
    val microphoneGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
)

internal sealed interface AssistantCommandState {
    data object Idle : AssistantCommandState
    data object Sending : AssistantCommandState
    data object Created : AssistantCommandState
    data object Waiting : AssistantCommandState
    data class Failed(val reason: String) : AssistantCommandState
}

internal data class AssistantSurfaceInput(
    val pendingDecisions: List<AssistantPendingDecision> = emptyList(),
    /** Decision 实时源未接线时为 false：不把“源不可用”伪装成“暂无待确认”。 */
    val pendingDecisionsAvailable: Boolean = true,
    val currentTasks: List<AssistantTask> = emptyList(),
    val health: AssistantPermissionHealth = AssistantPermissionHealth(),
    val command: AssistantCommandState = AssistantCommandState.Idle,
)

internal data class AssistantSurfaceUi(
    val pendingAvailable: Boolean,
    val pendingDecisions: List<AssistantPendingDecision>,
    val pendingEmpty: SurfaceText?,
    val currentTasks: List<AssistantTaskRow>,
    val currentEmpty: SurfaceText?,
    val permissionRows: List<AssistantPermissionRow>,
    val permissionsOk: Boolean,
    val feedback: SurfaceText?,
) {
    val hasContent: Boolean
        get() = feedback != null ||
            pendingDecisions.isNotEmpty() ||
            currentTasks.isNotEmpty() ||
            permissionRows.isNotEmpty()
}

internal object AssistantSurfaceProjection {
    fun project(input: AssistantSurfaceInput): AssistantSurfaceUi {
        val permissionRows = buildList {
            if (!input.health.overlayGranted) add(permissionRow(AssistantPermission.OVERLAY, SystemSurfaceText.S06_PERMISSION_OVERLAY))
            if (!input.health.microphoneGranted) add(permissionRow(AssistantPermission.MICROPHONE, SystemSurfaceText.S06_PERMISSION_MIC))
            if (!input.health.notificationsGranted) {
                add(permissionRow(AssistantPermission.NOTIFICATIONS, SystemSurfaceText.S06_PERMISSION_NOTIFICATIONS))
            }
        }
        return AssistantSurfaceUi(
            pendingAvailable = input.pendingDecisionsAvailable,
            pendingDecisions = input.pendingDecisions,
            pendingEmpty = if (input.pendingDecisionsAvailable && input.pendingDecisions.isEmpty()) {
                SurfaceText.Resource(SystemSurfaceText.S06_PENDING_EMPTY)
            } else {
                null
            },
            currentTasks = input.currentTasks.map { task ->
                AssistantTaskRow(
                    id = task.id,
                    label = task.title.trim().takeIf(String::isNotEmpty)
                        ?.let(SurfaceText::Literal)
                        ?: SurfaceText.Resource(SystemSurfaceText.S06_CURRENT_EMPTY),
                    status = if (task.stopping) SurfaceText.Resource(SystemSurfaceText.S05_STOPPING) else null,
                )
            },
            currentEmpty = if (input.currentTasks.isEmpty()) {
                SurfaceText.Resource(SystemSurfaceText.S06_CURRENT_EMPTY)
            } else {
                null
            },
            permissionRows = permissionRows,
            permissionsOk = permissionRows.isEmpty(),
            feedback = when (val command = input.command) {
                AssistantCommandState.Idle -> null
                AssistantCommandState.Sending -> SurfaceText.Resource(SystemSurfaceText.S06_SENDING)
                AssistantCommandState.Created -> SurfaceText.Resource(SystemSurfaceText.S06_CREATED)
                AssistantCommandState.Waiting -> SurfaceText.Resource(SystemSurfaceText.S06_WAITING)
                is AssistantCommandState.Failed -> SurfaceText.Resource(
                    SystemSurfaceText.S06_FAILED,
                    listOf(command.reason.ifBlank { "未知原因" }),
                )
            },
        )
    }

    private fun permissionRow(
        permission: AssistantPermission,
        labelKey: String,
    ): AssistantPermissionRow = AssistantPermissionRow(
        permission = permission,
        label = SurfaceText.Resource(labelKey),
        detail = SurfaceText.Resource(SystemSurfaceText.S06_PERMISSION_MISSING),
        actionLabel = SurfaceText.Resource(SystemSurfaceText.S06_ACTION_ENABLE),
    )
}
