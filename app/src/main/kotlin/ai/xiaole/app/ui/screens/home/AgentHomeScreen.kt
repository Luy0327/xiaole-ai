package ai.xiaole.app.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.xiaole.app.ui.components.chat.AgentChatBody
import ai.xiaole.app.ui.components.chat.AgentConversationLoadState
import ai.xiaole.app.ui.components.LocalRoleplayChat
import ai.xiaole.app.ui.components.LocalAgentBrowserSession
import ai.xiaole.app.agent.browser.BrowserSessionRegistry
import ai.xiaole.app.ui.components.chat.chatConversationCompositionKey
import ai.xiaole.app.ui.model.AgentChatHomeUiState
import ai.xiaole.app.ui.model.ConversationHistoryLoadState
import ai.xiaole.app.ui.model.AgentHomeAction
import ai.xiaole.app.ui.model.AgentModelPickerUiState
import ai.xiaole.app.ui.model.roleplayChatUi
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.model.AgentHomeDashboardUiState

/**
 * AgentChatHome：首屏为聊天主舞台。
 *
 * 顶部入口统一由 [ai.xiaole.app.ui.app.AgentAppShell] 提供，
 * 本 Screen 只负责消息流、Run trace、工具摘要和底部输入框。
 */
@Composable
internal fun AgentHomeScreen(
    state: AgentChatHomeUiState,
    modelPickerState: AgentModelPickerUiState,
    conversationKey: String?,
    onAction: (AgentHomeAction) -> Unit,
    isLoadingConversation: Boolean = false,
    conversationLoadFailed: Boolean = false,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    isDrawerOpen: Boolean = false,
    isBranching: Boolean = false,
    onDecisionAllow: (DecisionUiState) -> Unit = {},
    onDecisionReject: (DecisionUiState) -> Unit = {},
    onDecisionRationale: (DecisionUiState) -> Unit = {},
    onDecisionModifyInstruction: (DecisionUiState) -> Unit = {},
    dashboardState: AgentHomeDashboardUiState? = null,
    dashboardActions: AgentHomeDashboardActions? = null,
    topInset: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    // key 内保持完整分支，避免提前返回遗留无法转换为 DEX 的编译器标记。
    key(chatConversationCompositionKey(conversationKey)) {
        if (dashboardState != null && dashboardActions != null) {
            AgentHomeDashboardScreen(
                state = dashboardState,
                onOpenAutonomy = dashboardActions.onOpenAutonomy,
                onOpenDecision = dashboardActions.onOpenDecision,
                onOpenDecisionQueue = dashboardActions.onOpenDecisionQueue,
                onDeferDecision = dashboardActions.onDeferDecision,
                onOpenRun = dashboardActions.onOpenRun,
                onStopRun = dashboardActions.onStopRun,
                onStopAllRuns = dashboardActions.onStopAllRuns,
                onOpenCompletion = dashboardActions.onOpenCompletion,
                onPrefillShortcut = dashboardActions.onPrefillShortcut,
                onOpenNotificationSettings = dashboardActions.onOpenNotificationSettings,
                onOpenPermissionHealth = dashboardActions.onOpenPermissionHealth,
                onStartConversation = dashboardActions.onStartConversation,
                modifier = modifier,
            )
        } else if (!state.isConversationLoaded) {
            AgentConversationLoadState(
                isLoading = isLoadingConversation,
                failed = conversationLoadFailed,
                onRetry = { onAction(AgentHomeAction.RetryConversationLoad) },
                modifier = modifier,
            )
        } else {
            val browser = remember(conversationKey) {
                BrowserSessionRegistry.get(conversationKey ?: BrowserSessionRegistry.MANUAL_SESSION_KEY)
            }
            CompositionLocalProvider(
                LocalRoleplayChat provides state.roleplayChatUi(),
                LocalAgentBrowserSession provides browser,
            ) {
                AgentChatBody(
                    messages = state.messages,
                    modelPickerState = modelPickerState,
                    topInset = topInset,
                    isCompacting = state.isCompacting,
                    isBranching = isBranching,
                    input = state.input,
                    isStreaming = state.isStreaming,
                    reasoningEffort = state.reasoningEffort,
                    availableReasoningEfforts = state.availableReasoningEfforts,
                    pendingImages = state.pendingImages,
                    pendingFileReferences = state.pendingFileReferences,
                    queuedMessages = state.queuedMessages,
                    inputSyncVersion = state.inputSyncVersion,
                    focusInputOnSync = state.focusInputOnSync,
                    messageEdit = state.messageEdit,
                    onReasoningEffortChange = { onAction(AgentHomeAction.ReasoningEffortChanged(it)) },
                    onCompactContext = { onAction(AgentHomeAction.CompactContext) },
                    canCompactContext = state.canCompactContext,
                    onModelSelected = { onAction(AgentHomeAction.ModelSelected(it)) },
                    onSubmit = { text -> onAction(AgentHomeAction.SubmitMessage(text)) },
                    onInterruptAndSubmit = { text -> onAction(AgentHomeAction.InterruptAndSubmitMessage(text)) },
                    onSteerQueuedMessage = { id -> onAction(AgentHomeAction.SteerQueuedMessage(id)) },
                    onRecallQueuedMessage = { id, draft -> onAction(AgentHomeAction.RecallQueuedMessage(id, draft)) },
                    onRemoveQueuedMessage = { id -> onAction(AgentHomeAction.RemoveQueuedMessage(id)) },
                    onStop = { onAction(AgentHomeAction.StopRun) },
                    onAttachImage = { uri -> onAction(AgentHomeAction.ImageAttached(uri)) },
                    onRemoveImage = { id -> onAction(AgentHomeAction.RemoveImage(id)) },
                    onAttachFiles = { uris -> onAction(AgentHomeAction.FilesAttached(uris)) },
                    onAttachFolder = { uri -> onAction(AgentHomeAction.FolderAttached(uri)) },
                    onAttachFilePath = { path -> onAction(AgentHomeAction.FilePathAttached(path)) },
                    onRemoveFileReference = { id -> onAction(AgentHomeAction.RemoveFileReference(id)) },
                    onEditMessage = { id -> onAction(AgentHomeAction.EditMessage(id)) },
                    onCancelMessageEdit = { onAction(AgentHomeAction.CancelMessageEdit) },
                    onDeleteMessage = { id -> onAction(AgentHomeAction.DeleteMessage(id)) },
                    onRegenerateMessage = { id -> onAction(AgentHomeAction.RegenerateMessage(id)) },
                    onBranchMessage = { id ->
                        conversationKey?.let { onAction(AgentHomeAction.BranchConversation(it, id)) }
                    },
                    onSelectReplyCandidate = { id, index -> onAction(AgentHomeAction.SelectReplyCandidate(id, index)) },
                    onSuggestionClick = { prompt ->
                        onAction(AgentHomeAction.SubmitMessage(prompt))
                    },
                    onRunTraceClick = { onAction(AgentHomeAction.ExpandRunTrace) },
                    onOpenBrowser = { onAction(AgentHomeAction.OpenBrowser) },
                    pendingDecisions = state.decisions,
                    onDecisionAllow = onDecisionAllow,
                    onDecisionReject = onDecisionReject,
                    onDecisionRationale = onDecisionRationale,
                    onDecisionModifyInstruction = onDecisionModifyInstruction,
                    hasEarlierMessages = state.hasEarlierMessages,
                    messageStartIndex = state.messageStartIndex,
                    historyLoadState = historyLoadState,
                    onLoadEarlierMessages = { onAction(AgentHomeAction.LoadEarlierMessages) },
                    onHistoryViewportChanged = { onAction(AgentHomeAction.HistoryViewportChanged(it)) },
                    isDrawerOpen = isDrawerOpen,
                    modifier = modifier,
                )
            }
        }
    }
}
