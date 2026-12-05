package ai.xiaole.app.ui.screens.home

import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi

/** 宿主接线契约：主页只发意图，不持有导航、执行或未读状态。 */
internal data class AgentHomeDashboardActions(
    val onOpenAutonomy: () -> Unit,
    val onOpenDecision: (HomeDecisionUi) -> Unit,
    val onOpenDecisionQueue: () -> Unit,
    val onDeferDecision: (String) -> Unit,
    val onOpenRun: (String) -> Unit,
    val onStopRun: (String) -> Unit,
    val onStopAllRuns: (List<String>) -> Unit,
    /** 宿主负责 ACK/已读标记；UI 不在本地乐观清除。 */
    val onOpenCompletion: (HomeCompletionUi) -> Unit,
    /** 只把文字填入 P20 编辑草稿，不派发 Runtime Run。 */
    val onPrefillShortcut: (String) -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenPermissionHealth: () -> Unit,
    val onStartConversation: () -> Unit,
)
