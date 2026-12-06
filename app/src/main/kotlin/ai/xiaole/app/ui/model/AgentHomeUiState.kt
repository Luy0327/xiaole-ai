package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable

@Immutable
internal enum class HomeRunStatus {
    QUEUED,
    RUNNING,
    AWAITING_DECISION,
    AWAITING_PERMISSION,
    PAUSED,
    RETRYING,
    SUCCEEDED,
    PARTIAL,
    FAILED,
    CANCELLED,
    SKIPPED,
    INTERRUPTED,
    UNKNOWN_RESULT,
}

@Immutable
internal data class HomeRunUi(
    val runId: String,
    val title: String,
    val status: HomeRunStatus,
    val currentStep: String?,
    val completedSteps: Int?,
    /** 正交停止标志；运行/重试事实未被覆盖，直到 Runtime 发布后续结果。 */
    val stopping: Boolean = false,
) {
    val canStop: Boolean
        get() = !stopping && status in STOPPABLE_STATUSES

    private companion object {
        val STOPPABLE_STATUSES = setOf(
            HomeRunStatus.QUEUED,
            HomeRunStatus.RUNNING,
            HomeRunStatus.PAUSED,
            HomeRunStatus.RETRYING,
        )
    }
}

@Immutable
internal data class HomeAggregateUi(
    val count: Int,
    val spotlight: HomeRunUi,
    val runs: List<HomeRunUi>,
    val pendingDecisionCount: Int,
)

@Immutable
internal data class AgentHomeDashboardUiState(
    val presence: HomePresenceUi,
    val autonomy: HomeAutonomyUi,
    val decisionQueue: List<HomeDecisionUi>,
    val aggregate: HomeAggregateUi?,
    val unreadCompletions: List<HomeCompletionUi>,
    val shortcuts: List<HomeShortcutUi>,
    val notificationUnavailable: Boolean = false,
    val notificationActionAvailable: Boolean = false,
    val notificationDismissed: Boolean = false,
    val backgroundRestriction: String? = null,
)

@Immutable
internal data class HomePresenceUi(
    val mode: HomePresenceMode,
    val activeCount: Int,
    val pendingDecisionCount: Int,
)

internal enum class HomePresenceMode { IDLE, WORKING, NEEDS_DECISION }

@Immutable
internal data class HomeDecisionUi(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val summary: String,
    val taskTitle: String,
    val sourceLabel: String,
    val risk: HomeRiskUi?,
    val reversible: Boolean?,
    val requestedAtEpochMs: Long?,
    val conversationId: String? = null,
)

internal enum class HomeRiskUi { LOW, MEDIUM, HIGH }

@Immutable
internal data class HomeCompletionUi(
    val runId: String,
    val title: String,
    val summary: String,
    val completedAtEpochMs: Long,
    val unread: Boolean,
)

@Immutable
internal data class HomeShortcutUi(
    val id: String,
    val label: String,
    val prompt: String,
)

@Immutable
internal data class HomeAutonomyUi(
    val rules: Map<HomeDelegableDomain, HomeAutonomyRule>,
)

internal enum class HomeDelegableDomain { LOCAL_FILES, SYSTEM_SETTINGS, EXTERNAL_ACTIONS, BACKGROUND_CONTROL }
internal enum class HomeAutonomyRule { CONFIRM, AUTO }
internal sealed interface HomeAutonomyLabel {
    data object EveryTime : HomeAutonomyLabel
    data class Partial(val automaticDomains: List<HomeDelegableDomain>) : HomeAutonomyLabel
    data object AllAutomatic : HomeAutonomyLabel
}

/**
 * 首屏 AgentChatHome 的状态。
 * 当前与 AgentChatUiState 结构相同，保留独立类型以便后续扩展首页专属字段。
 */
internal typealias AgentChatHomeUiState = AgentChatUiState

@Immutable
data class ActiveRunSummaryUi(
    val runId: String,
    val status: RunStatusUi,
    val title: String,
    val elapsedLabel: String,
    val currentStep: String,
)

@Immutable
data class RunSummaryUi(
    val runId: String,
    val status: RunStatusUi,
    val title: String,
    val timeLabel: String,
    val toolCount: Int,
    val durationLabel: String,
)

@Immutable
enum class RunStatusUi {
    Running,
    Success,
    Failed,
    Cancelled,
}
