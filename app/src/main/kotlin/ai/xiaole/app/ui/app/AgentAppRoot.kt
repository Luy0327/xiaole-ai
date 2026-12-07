package ai.xiaole.app.ui.app

import ai.xiaole.app.agent.rootworker.RootCommandGatewayAdapter
import ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload
import ai.xiaole.app.agent.runtime.archive.AgentRuntimeResultStore
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunner
import ai.xiaole.app.autonomy.AutonomyPolicyRepository
import ai.xiaole.app.autonomy.AutonomyPolicyStoreProvider
import ai.xiaole.app.autonomy.AutonomyRule
import ai.xiaole.app.autonomy.SharedPreferencesAutonomyPolicyStorage
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.R
import ai.xiaole.app.agent.device.BoundedRootCommandExecutor
import ai.xiaole.app.agent.device.DeviceLocationProvider
import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.scheduler.ScheduledDecisionFlow
import ai.xiaole.app.ui.components.decision.DecisionOnRejectUi
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.components.decision.toDecisionUiState
import ai.xiaole.app.ui.screens.taskdetail.DecisionDetailScreen
import ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreen
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskEditorScreen
import ai.xiaole.app.ui.screens.scheduled.ScheduledTasksScreen
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.repository.ScheduledTaskRepository
import ai.xiaole.app.ui.screens.settings.AppearanceSettingsScreen
import ai.xiaole.app.ui.IncomingShareRequest
import ai.xiaole.app.ui.DecisionLaunchRequest
import ai.xiaole.app.ui.screens.settings.SettingsScreen
import ai.xiaole.app.ui.components.ChatImagePreviewHost
import ai.xiaole.app.ui.components.DialogActions
import ai.xiaole.app.ui.components.LocalChatImagePreviewer
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.model.AgentHomeAction
import ai.xiaole.app.ui.model.AgentHomeDashboardUiState
import ai.xiaole.app.ui.model.AgentMemoryAction
import ai.xiaole.app.ui.model.CompanionLifeAction
import ai.xiaole.app.ui.model.CompanionPersonMemoryAction
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi
import ai.xiaole.app.ui.model.HomeRunStatus
import ai.xiaole.app.ui.model.HomeRunUi
import ai.xiaole.app.ui.model.HomeShortcutUi
import ai.xiaole.app.ui.model.AgentSkillsAction
import ai.xiaole.app.ui.model.AgentSystemEnhanceAction
import ai.xiaole.app.ui.model.AgentToolsAction
import ai.xiaole.app.ui.model.ConversationSummaryUi
import ai.xiaole.app.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import ai.xiaole.app.ui.model.PermissionHealthAction
import ai.xiaole.app.ui.model.PermissionStatusUi
import ai.xiaole.app.ui.model.roleplayChatUi
import ai.xiaole.app.ui.navigation.AgentNavigator
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.ui.screens.providers.CommunityCatalogProviderScreen
import ai.xiaole.app.ui.screens.providers.CommunityCatalogScreen
import ai.xiaole.app.ui.screens.providers.ModelProviderDetailScreen
import ai.xiaole.app.ui.screens.providers.ModelProviderListScreen
import ai.xiaole.app.ui.screens.backup.DataBackupScreen
import ai.xiaole.app.ui.screens.browser.AgentBrowserActivity
import ai.xiaole.app.agent.browser.BrowserSessionRegistry
import ai.xiaole.app.ui.screens.characters.CharacterDetailScreen
import ai.xiaole.app.ui.screens.characters.CharacterEditorScreen
import ai.xiaole.app.ui.screens.characters.CharacterLibraryScreen
import ai.xiaole.app.ui.screens.characters.CharacterMemoryScreen
import ai.xiaole.app.ui.screens.characters.CharacterPersonaScreen
import ai.xiaole.app.ui.screens.enhance.SystemEnhanceScreen
import ai.xiaole.app.ui.screens.home.AgentHomeDashboardScreen
import ai.xiaole.app.ui.screens.home.AgentHomeScreen
import ai.xiaole.app.ui.screens.dashboard.AutonomyPolicyScreen
import ai.xiaole.app.ui.state.HomeDashboardProjection
import ai.xiaole.app.ui.screens.inbox.TaskInboxScreen
import ai.xiaole.app.ui.screens.dashboard.CapabilityCatalogScreen
import ai.xiaole.app.ui.screens.dashboard.CapabilityDetailScreen
import ai.xiaole.app.ui.screens.dashboard.CapabilityHubScreen
import ai.xiaole.app.ui.screens.dashboard.buildCapabilityCards
import ai.xiaole.app.ui.screens.dashboard.capabilityGrantStore
import ai.xiaole.app.ui.screens.dashboard.HubAction
import ai.xiaole.app.ui.screens.mcp.McpServerDetailScreen
import ai.xiaole.app.ui.screens.mcp.McpServersScreen
import ai.xiaole.app.ui.screens.memory.AgentMemoryScreen
import ai.xiaole.app.ui.screens.companion.CompanionLifeScreen
import ai.xiaole.app.ui.screens.companion.CompanionPersonMemoryScreen
import ai.xiaole.app.ui.screens.companion.CompanionRelationshipScreen
import ai.xiaole.app.ui.screens.permissions.PermissionHealthScreen
import ai.xiaole.app.ui.screens.settings.AssistantOverlaySettingsScreen
import ai.xiaole.app.ui.screens.settings.ConversationTitleSettingsScreen
import ai.xiaole.app.ui.screens.skills.AgentSkillsScreen
import ai.xiaole.app.ui.screens.subagent.SubagentSettingsScreen
import ai.xiaole.app.ui.screens.terminal.LinuxEnvironmentScreen
import ai.xiaole.app.ui.screens.terminal.LinuxFilesScreen
import ai.xiaole.app.ui.screens.terminal.SharedFoldersScreen
import ai.xiaole.app.ui.screens.terminal.TerminalEntryScreen
import ai.xiaole.app.ui.screens.terminal.WorkspaceScreen
import ai.xiaole.app.ui.screens.imagegen.ImageGenGalleryScreen
import ai.xiaole.app.ui.screens.imagegen.ImageGenSettingsScreen
import ai.xiaole.app.ui.screens.tools.AgentToolsScreen
import ai.xiaole.app.ui.screens.tools.WebToolsSettingsScreen
import ai.xiaole.app.ui.screens.voice.SpeechOssScreen
import ai.xiaole.app.ui.screens.voice.SpeechRecognitionScreen
import ai.xiaole.app.ui.screens.voice.SpeechSettingsScreen
import ai.xiaole.app.ui.screens.voice.SpeechSynthesisScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ai.xiaole.app.ui.state.AgentAppState
import ai.xiaole.app.ui.state.ArchivedConversationRequest
import ai.xiaole.app.ui.state.CharacterLibraryViewModel
import ai.xiaole.app.ui.state.CommunityCatalogViewModel
import ai.xiaole.app.ui.state.TaskInboxTask
import ai.xiaole.app.ui.state.ConversationMarkdownExporter
import ai.xiaole.app.ui.state.buildToolsState

/**
 * Agent App 根组件：持有本地导航栈，并把 Screen actions 交给 [AgentAppState]。
 */
@Composable
fun AgentAppRoot(
    assistantConversationKey: String? = null,
    requestedConversationId: String? = null,
    onRequestedConversationOpened: () -> Unit = {},
    requestedArchivedConversation: ArchivedConversationRequest? = null,
    onArchivedConversationOpened: () -> Unit = {},
    requestedScheduledTaskId: String? = null,
    onScheduledTaskOpened: () -> Unit = {},
    requestedDecision: DecisionLaunchRequest? = null,
    onDecisionOpened: () -> Unit = {},
    sharedContent: IncomingShareRequest? = null,
    onSharedContentAccepted: () -> Unit = {},
    openSpeechSettings: Boolean = false,
    openTerminal: Boolean = false,
    onTerminalOpened: () -> Unit = {},
    onSpeechSettingsOpened: () -> Unit = {},
    onAssistantConversationOpened: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val backStack = rememberNavBackStack<AppRoute>(AppRoute.Dashboard)
    var savedSectionStacks by rememberSaveable { mutableStateOf("") }
    var decisionQueue by remember { mutableStateOf<List<DecisionQueueItem>>(emptyList()) }
    LaunchedEffect(openSpeechSettings) {
        if (openSpeechSettings) {
            if (backStack.lastOrNull() != AppRoute.SpeechSettings) backStack.add(AppRoute.SpeechSettings)
            onSpeechSettingsOpened()
        }
    }
    LaunchedEffect(openTerminal) {
        if (openTerminal) {
            if (backStack.lastOrNull() != AppRoute.Terminal) backStack.add(AppRoute.Terminal)
            onTerminalOpened()
        }
    }
    LaunchedEffect(requestedDecision) {
        val request = requestedDecision ?: return@LaunchedEffect
        val route = AppRoute.DecisionDetail(
            decisionId = request.decisionId,
            taskId = request.taskId,
            runId = request.runId,
            conversationId = request.conversationId,
        )
        decisionQueue = listOf(
            DecisionQueueItem(
                decisionId = request.decisionId,
                taskId = request.taskId,
                runId = request.runId,
                conversationId = request.conversationId,
            ),
        )
        if (backStack.lastOrNull() != route) backStack.add(route)
        onDecisionOpened()
    }
    val navigator = remember(backStack) {
        AgentNavigator(backStack, savedSectionStacks) { savedSectionStacks = it }
    }
    var navigationResetKey by rememberSaveable { mutableIntStateOf(0) }
    val appViewModel = viewModel<AgentAppViewModel>()
    val agentState = appViewModel.state
    // P10/P63 共用同一个策略仓库；页面不得各自创建实例。
    val autonomyRepository = remember(context.applicationContext) {
        AutonomyPolicyStoreProvider.get(context)
    }
    val autonomyPolicy by autonomyRepository.policy.collectAsStateWithLifecycle()
    val skills = appViewModel.skills
    val memory = appViewModel.memory
    val companionLife = appViewModel.companionLife
    val companionRelationships = appViewModel.companionRelationships
    val companionPersonMemory = appViewModel.companionPersonMemory
    val permissionHealth = appViewModel.permissionHealth
    val rootState by RootAccess.state.collectAsStateWithLifecycle()
    val terminalState by appViewModel.terminalStore.uiState.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val toolsState = remember(configuration) { buildToolsState(context) }
    val characterStore = viewModel<CharacterLibraryViewModel>().store
    val communityCatalogStore = viewModel<CommunityCatalogViewModel>().store
    val requestExecutionNotifications = rememberExecutionNotificationRequest()
    val requestLocalNetworkPermission = rememberLocalNetworkPermissionRequest(permissionHealth::refreshPermissionHealth)
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionHealth.refreshPermissionHealth()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                RootAccess.refresh(context)
                permissionHealth.refreshPermissionHealth()
                agentState.refreshRuntimeResults()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var conversationPaneOpen by rememberSaveable { mutableStateOf(false) }
    var conversationRenameTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var conversationDeleteTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var conversationExportTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var messageDeleteTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    var messageRegenerateTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    val conversationExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val target = conversationExportTarget
        conversationExportTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            try {
                val markdown = agentState.exportConversationMarkdown(target.id)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                withContext(Dispatchers.IO) {
                    output.use { it.write(markdown.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(
                    context,
                    resources.getString(R.string.conversation_exported),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.conversation_export_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(XiaoleApp.serviceInstance)
    }

    LaunchedEffect(requestedConversationId) {
        val conversationId = requestedConversationId ?: return@LaunchedEffect
        agentState.selectConversation(conversationId)
        conversationPaneOpen = false
        navigator.popToChat()
        onRequestedConversationOpened()
    }

    LaunchedEffect(requestedArchivedConversation) {
        val request = requestedArchivedConversation ?: return@LaunchedEffect
        // 外部入口的结果要先导入归档才有会话；找不到时停在当前界面，不切到无关的会话。
        if (agentState.openArchivedConversation(request.source, request.conversationKey)) {
            conversationPaneOpen = false
            navigator.popToChat()
        }
        onArchivedConversationOpened()
    }

    LaunchedEffect(requestedScheduledTaskId) {
        val taskId = requestedScheduledTaskId ?: return@LaunchedEffect
        conversationPaneOpen = false
        navigator.push(AppRoute.TaskDetail("scheduled_task", taskId))
        onScheduledTaskOpened()
    }

    LaunchedEffect(assistantConversationKey) {
        val conversationKey = assistantConversationKey ?: return@LaunchedEffect
        val opened = agentState.openAssistantConversation(conversationKey)
        if (opened) {
            conversationPaneOpen = false
            // 接管落到主聊天舞台：与主界面同一页面、同一侧边对话列表，不再开独立对话页。
            navigator.popToChat()
        }
        onAssistantConversationOpened(opened)
    }

    LaunchedEffect(sharedContent) {
        val request = sharedContent ?: return@LaunchedEffect
        focusManager.clearFocus()
        conversationPaneOpen = false
        if (backStack.lastOrNull() != AppRoute.Chat) {
            navigator.popToChat()
            navigationResetKey++
        }
        agentState.acceptSharedContent(request)
        onSharedContentAccepted()
    }

    fun pushRoute(
        route: AppRoute,
        restoreConversationPaneOnBack: Boolean = conversationPaneOpen,
    ) {
        conversationPaneOpen = restoreConversationPaneOnBack
        navigator.push(route)
    }

    fun popRoute() {
        if (!navigator.pop()) {
            (context as? Activity)?.finish()
        }
    }

    fun selectConversation(conversationId: String) {
        focusManager.clearFocus()
        agentState.selectConversation(conversationId)
        navigator.popToChat()
        conversationPaneOpen = false
    }

    fun createConversation() {
        focusManager.clearFocus()
        agentState.createConversation()
        navigator.popToChat()
        conversationPaneOpen = false
    }

    fun openConversationBrowser() {
        focusManager.clearFocus()
        val sessionKey = agentState.conversationPaneState.selectedConversationId
            ?: BrowserSessionRegistry.MANUAL_SESSION_KEY
        context.startActivity(AgentBrowserActivity.createIntent(context, sessionKey))
    }

    @Composable
    fun RoutedShell(
        route: AppRoute,
        applyShellPadding: Boolean = true,
        content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
    ) {
        val isHome = route is AppRoute.Chat
        val hasPermissionAttention = permissionHealth.permissionHealthState.items.any { item ->
            item.id in CorePermissionAttentionIds &&
                (item.status == PermissionStatusUi.Missing || item.status == PermissionStatusUi.Warning)
        }
        AgentAppShell(
            currentRoute = route,
            isCurrentRoute = backStack.lastOrNull() == route,
            conversationPaneState = agentState.conversationPaneState,
            isConversationPaneOpen = conversationPaneOpen,
            onBack = { popRoute() },
            onOpenConversationPane = { conversationPaneOpen = true },
            onDismissConversationPane = { conversationPaneOpen = false },
            onSearchConversations = { query -> agentState.updateSearchQuery(query) },
            onNewConversation = { createConversation() },
            onOpenTerminal = { pushRoute(AppRoute.Terminal) },
            onOpenBrowser = { openConversationBrowser() },
            onSelectConversation = { conversationId -> selectConversation(conversationId) },
            onConversationTogglePin = { conversation ->
                agentState.toggleConversationPin(conversation.id)
            },
            onConversationRename = { conversation ->
                conversationRenameTarget = conversation
            },
            onConversationExport = { conversation ->
                conversationExportTarget = conversation
                conversationExportLauncher.launch(
                    ConversationMarkdownExporter.defaultFileName(
                        title = conversation.title.ifBlank { conversation.preview },
                        fallback = resources.getString(R.string.conversation_export_default_name),
                    ),
                )
            },
            onConversationDelete = { conversation ->
                conversationDeleteTarget = conversation
            },
            onOpenTools = { pushRoute(AppRoute.Tools) },
            onOpenSkills = { pushRoute(AppRoute.Skills) },
            onOpenScheduledTasks = { pushRoute(AppRoute.ScheduledTasks) },
            onOpenCharacters = { pushRoute(AppRoute.Characters) },
            onOpenPermissions = { pushRoute(AppRoute.Permissions) },
            onOpenSettings = { pushRoute(AppRoute.Settings) },
            onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
            onTopLevelSelected = { target -> navigator.selectTopLevel(target) },
            homeTitle = if (isHome) agentState.currentConversationTitle else null,
            homeCharacter = if (isHome) agentState.homeState.roleplayChatUi() else null,
            homeModelPickerState = if (isHome) agentState.modelPickerState else null,
            isHomeStreaming = isHome && agentState.homeState.isStreaming,
            hasPermissionAttention = isHome && hasPermissionAttention,
            onHomeModelSelected = agentState::selectModel,
            onOpenCharacter = {
                agentState.homeState.roleplay?.let { pushRoute(AppRoute.CharacterDetail(it.characterId)) }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (applyShellPadding) Modifier.padding(padding) else Modifier)
            ) {
                content(padding)
            }
        }
    }

    val swipeBackDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        NavSwipeDirection.RightToLeft
    } else {
        NavSwipeDirection.LeftToRight
    }
    ChatImagePreviewHost {
        val previewer = LocalChatImagePreviewer.current
        LaunchedEffect(previewer, navigationResetKey) {
            snapshotFlow { backStack.lastOrNull() }.collect {
                if (previewer?.request != null) {
                    previewer.closeImmediately()
                }
            }
        }
        key(navigationResetKey) {
            val activeSwipeDismiss = LocalAppearanceSettings.current.swipeDismissEnabled
                .let { enabled -> swipeBackDirection.takeIf { enabled } }
            NavDisplay(
                backStack = backStack,
                onBack = { popRoute() },
                effects = NavDisplayEffects(
                    cornerClipRadius = rememberNavSystemCornerRadius(),
                ),
            ) {
                    entry<AppRoute.Dashboard>(swipeDismiss = null) {
                        RoutedShell(route = AppRoute.Dashboard) {
                            val scheduledTasks by remember(context) {
                                ScheduledTaskRepository.observeTasks(context)
                            }.collectAsStateWithLifecycle(initialValue = emptyList())
                            val facts by produceState(
                                initialValue = ai.xiaole.app.ui.state.HomeDashboardFacts(),
                                scheduledTasks,
                                navigationResetKey,
                            ) {
                                while (isActive) {
                                    value = ai.xiaole.app.ui.state.HomeDashboardFacts.load(context, scheduledTasks)
                                    delay(1_000)
                                }
                            }
                            val notificationsGranted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            val shortcuts = listOf(
                                HomeShortcutUi(
                                    id = "organize_files",
                                    label = stringResource(R.string.ui2_home_shortcut_organize_files_label),
                                    prompt = stringResource(R.string.ui2_home_shortcut_organize_files_prompt),
                                ),
                                HomeShortcutUi(
                                    id = "summarize",
                                    label = stringResource(R.string.ui2_home_shortcut_summarize_label),
                                    prompt = stringResource(R.string.ui2_home_shortcut_summarize_prompt),
                                ),
                                HomeShortcutUi(
                                    id = "plan",
                                    label = stringResource(R.string.ui2_home_shortcut_plan_label),
                                    prompt = stringResource(R.string.ui2_home_shortcut_plan_prompt),
                                ),
                                HomeShortcutUi(
                                    id = "device_check",
                                    label = stringResource(R.string.ui2_home_shortcut_device_check_label),
                                    prompt = stringResource(R.string.ui2_home_shortcut_device_check_prompt),
                                ),
                            )
                            val dashboardState = facts.uiState(
                                policy = autonomyPolicy,
                                shortcuts = shortcuts,
                                titleForRun = agentState::conversationTitleForRun,
                                isStopRequested = agentState::isRunStopRequested,
                                notificationUnavailable = !notificationsGranted,
                                notificationActionAvailable = true,
                            )
                            fun stopDashboardRun(runId: String) {
                                val scheduled = facts.scheduledRuns[runId]
                                if (scheduled != null) {
                                    ScheduledTaskRunner.cancelRunningTask(context, scheduled.taskId)
                                } else {
                                    agentState.stopRun(runId)
                                }
                            }
                            AgentHomeDashboardScreen(
                                state = dashboardState,
                                onOpenAutonomy = { pushRoute(AppRoute.Autonomy) },
                                onOpenDecision = { decision ->
                                    val queue = dashboardState.decisionQueue.map { item ->
                                        DecisionQueueItem(
                                            decisionId = item.decisionId,
                                            taskId = item.taskId,
                                            runId = item.runId,
                                            conversationId = item.conversationId,
                                        )
                                    }
                                    val index = queue.indexOfFirst { it.decisionId == decision.decisionId }
                                        .coerceAtLeast(0)
                                    decisionQueue = queue
                                    pushRoute((queue.getOrNull(index) ?: DecisionQueueItem(
                                        decisionId = decision.decisionId,
                                        taskId = decision.taskId,
                                        runId = decision.runId,
                                        conversationId = decision.conversationId,
                                    )).route())
                                },
                                onOpenDecisionQueue = { navigator.selectTopLevel(AppRoute.Workbench) },
                                onDeferDecision = { /* 仅调整本屏队列顺序，不裁决 Decision。 */ },
                                onOpenRun = { runId ->
                                    if (agentState.selectConversationForRun(runId)) {
                                        conversationPaneOpen = false
                                        navigator.popToChat()
                                    } else {
                                        val run = facts.scheduledRuns[runId]
                                        val task = run?.let { facts.scheduledTasks[it.taskId] }
                                        val archiveKey = run?.archiveConversationKey?.takeIf(String::isNotBlank)
                                        if (run != null && task != null && archiveKey != null) {
                                            uiScope.launch {
                                                if (agentState.openScheduledTaskRun(
                                                        runId = run.id,
                                                        archiveConversationKey = archiveKey,
                                                        taskTitle = task.name,
                                                        taskPrompt = task.prompt,
                                                        isRunning = facts.activeRuns.any { it.runId == run.id },
                                                    )
                                                ) {
                                                    conversationPaneOpen = false
                                                    navigator.popToChat()
                                                }
                                            }
                                        }
                                    }
                                },
                                onStopRun = ::stopDashboardRun,
                                onStopAllRuns = { ids -> ids.forEach(::stopDashboardRun) },
                                onOpenCompletion = { completion ->
                                    val completed = facts.completions.firstOrNull {
                                        it.result.runId.ifBlank { it.handoff.id } == completion.runId
                                    } ?: return@AgentHomeDashboardScreen
                                    uiScope.launch {
                                        withContext(Dispatchers.IO) {
                                            AgentRuntimeResultStore.remove(context, completion.runId)
                                        }
                                        val payload = AgentUiHandoffPayload.from(completed.handoff.payload)
                                        val external = AgentExternalArchivePayload.from(completed.handoff.payload)
                                        val opened = when (completed.handoff.source) {
                                            AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE -> {
                                                agentState.selectConversation(payload.conversationId)
                                                true
                                            }
                                            else -> external?.conversationKey?.let { key ->
                                                agentState.openArchivedConversation(completed.handoff.source, key)
                                            } == true
                                        }
                                        if (opened) {
                                            conversationPaneOpen = false
                                            navigator.popToChat()
                                        }
                                    }
                                },
                                onPrefillShortcut = { text ->
                                    agentState.acceptSharedContent(IncomingShareRequest(text = text))
                                    conversationPaneOpen = false
                                    navigator.popToChat()
                                    navigationResetKey++
                                },
                                onOpenNotificationSettings = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            },
                                        )
                                    }
                                },
                                onOpenPermissionHealth = { pushRoute(AppRoute.Permissions) },
                                onStartConversation = { navigator.popToChat() },
                            )
                        }
                    }
                    entry<AppRoute.Autonomy>(swipeDismiss = activeSwipeDismiss) {
                        AutonomyPolicyScreen(
                            policy = autonomyPolicy,
                            onSetRule = autonomyRepository::setRule,
                            onSetAllDelegable = autonomyRepository::setAllDelegable,
                            onRestoreDefaults = autonomyRepository::restoreDefaults,
                            onSetScope = { domain, scope ->
                                autonomyRepository.update { it.withScope(domain, scope) }
                            },
                            onSetExpiry = { domain, expiry ->
                                autonomyRepository.update { it.withExpiry(domain, expiry) }
                            },
                            onRevokeException = { exceptionId ->
                                autonomyRepository.update { it.removeException(exceptionId) }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.Workbench>(swipeDismiss = null) {
                        RoutedShell(route = AppRoute.Workbench) {
                            val scheduledTasks by remember(context) {
                                ScheduledTaskRepository.observeTasks(context)
                            }.collectAsStateWithLifecycle(initialValue = emptyList())
                            val inboxTasks by produceState(
                                initialValue = emptyList<TaskInboxTask>(),
                                scheduledTasks,
                                navigationResetKey,
                            ) {
                                value = withContext(Dispatchers.IO) {
                                    val titles = agentState.conversationTitlesSnapshot()
                                    val scheduled = scheduledTasks.map { task ->
                                        val latestRun = ScheduledTaskRepository.listRuns(
                                            taskId = task.id,
                                            limit = 1,
                                            context = context,
                                        ).firstOrNull()
                                        TaskInboxTask.fromScheduled(
                                            task = task,
                                            pendingDecisionId = latestRun?.pendingDecisionId,
                                            runId = latestRun?.id,
                                        )
                                    }
                                    val chatDecisions = AgentRunCheckpointStore.list(context).mapNotNull { checkpoint ->
                                        val decision = AgentRunCheckpointStore.findPendingDecision(checkpoint.events)
                                            ?: return@mapNotNull null
                                        val conversationId = AgentUiHandoffPayload
                                            .from(checkpoint.handoff.payload)
                                            .conversationId
                                            .ifBlank { null }
                                        TaskInboxTask(
                                            id = decision.taskId,
                                            title = conversationId?.let(titles::get).orEmpty(),
                                            source = ai.xiaole.app.ui.state.TaskInboxSource.CHAT,
                                            lastStatus = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                                            updatedAt = checkpoint.updatedAt,
                                            lastRunAt = checkpoint.updatedAt,
                                            summary = decision.actionScope,
                                            pendingDecisionId = decision.decisionId,
                                            runId = decision.runId,
                                            conversationId = conversationId,
                                            archiveSource = checkpoint.handoff.source,
                                        )
                                    }
                                    val archived = AgentRunArchiveStore.list(context).map(TaskInboxTask::fromArchivedRun)
                                    (scheduled + chatDecisions).distinctBy(TaskInboxTask::id) + archived
                                }
                            }
                            TaskInboxScreen(
                                tasks = inboxTasks,
                                onBack = { navigator.selectTopLevel(AppRoute.Dashboard) },
                                onOpenTask = { item ->
                                    when (item.source) {
                                        ai.xiaole.app.ui.state.TaskInboxSource.SCHEDULED ->
                                            pushRoute(AppRoute.TaskDetail(item.source.sourceType, item.id))
                                        ai.xiaole.app.ui.state.TaskInboxSource.CHAT -> {
                                            item.conversationId?.let(agentState::selectConversation)
                                            navigator.popToChat()
                                        }
                                        ai.xiaole.app.ui.state.TaskInboxSource.SYSTEM -> {
                                            val source = item.archiveSource
                                            val key = item.conversationId
                                            if (source != null && key != null) {
                                                uiScope.launch {
                                                    if (agentState.openArchivedConversation(source, key)) {
                                                        navigator.popToChat()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                onOpenDecision = { item ->
                                    val decisionId = item.pendingDecisionId ?: return@TaskInboxScreen
                                    val runId = item.runId
                                    if (runId == null) {
                                        pushRoute(AppRoute.TaskDetail(item.source.sourceType, item.id))
                                    } else {
                                        val queue = ai.xiaole.app.ui.state.TaskInboxProjection.build(inboxTasks)
                                            .decisionQueue
                                            .mapNotNull { queued ->
                                                val queuedDecision = queued.pendingDecisionId ?: return@mapNotNull null
                                                val queuedRunId = queued.runId ?: return@mapNotNull null
                                                DecisionQueueItem(
                                                    decisionId = queuedDecision,
                                                    taskId = queued.id,
                                                    runId = queuedRunId,
                                                    conversationId = queued.conversationId,
                                                )
                                            }
                                        val index = queue.indexOfFirst { it.decisionId == decisionId }
                                            .coerceAtLeast(0)
                                        decisionQueue = queue
                                        pushRoute((queue.getOrNull(index) ?: DecisionQueueItem(
                                            decisionId = decisionId,
                                            taskId = item.id,
                                            runId = runId,
                                            conversationId = item.conversationId,
                                        )).route())
                                    }
                                },
                                onOpenScheduled = { pushRoute(AppRoute.ScheduledTasks) },
                                onCreateScheduled = { pushRoute(AppRoute.ScheduledTaskEditor()) },
                            )
                        }
                    }
                    entry<AppRoute.ToolCatalog>(swipeDismiss = null) {
                        RoutedShell(route = AppRoute.ToolCatalog) {
                            CapabilityCatalogScreen(
                                groups = toolsState.groups,
                                grants = capabilityGrantStore(context),
                                onOpenCapability = { pushRoute(AppRoute.CapabilityDetail(it)) },
                                onBack = { navigator.selectTopLevel(AppRoute.Dashboard) },
                            )
                        }
                    }
                    entry<AppRoute.CapabilityDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        val grants = capabilityGrantStore(context)
                        val card = buildCapabilityCards(toolsState.groups, grants::isEnabled)
                            .firstOrNull { it.id == route.capabilityId }
                        if (card == null) {
                            LaunchedEffect(route) { popRoute() }
                        } else {
                            CapabilityDetailScreen(
                                card = card,
                                grants = grants,
                                onBack = ::popRoute,
                            )
                        }
                    }
                    entry<AppRoute.Security>(swipeDismiss = null) {
                        RoutedShell(route = AppRoute.Security) {
                            CapabilityHubScreen(
                                title = stringResource(R.string.security_title),
                                summary = stringResource(R.string.security_summary),
                                actions = listOf(
                                    HubAction(
                                        stringResource(R.string.security_permissions),
                                        stringResource(R.string.route_permissions),
                                    ) { pushRoute(AppRoute.Permissions) },
                                    HubAction(
                                        stringResource(R.string.security_root),
                                        stringResource(R.string.route_system_enhancements),
                                    ) { pushRoute(AppRoute.SystemEnhance) },
                                ),
                                notice = stringResource(R.string.dashboard_security_notice),
                            )
                        }
                    }
                    entry<AppRoute.Profile>(swipeDismiss = null) {
                        RoutedShell(route = AppRoute.Profile) {
                            CapabilityHubScreen(
                                title = stringResource(R.string.profile_title),
                                summary = stringResource(R.string.profile_summary),
                                actions = listOf(
                                    HubAction(
                                        stringResource(R.string.ui2_autonomy_title),
                                        stringResource(R.string.ui2_autonomy_explanation),
                                    ) { pushRoute(AppRoute.Autonomy) },
                                    HubAction(
                                        stringResource(R.string.profile_providers),
                                        stringResource(R.string.route_model_providers),
                                    ) { pushRoute(AppRoute.ModelProviders) },
                                    HubAction(
                                        stringResource(R.string.profile_settings),
                                        stringResource(R.string.route_settings),
                                    ) { pushRoute(AppRoute.Settings) },
                                    HubAction(
                                        stringResource(R.string.profile_backup),
                                        stringResource(R.string.data_backup_title),
                                    ) { pushRoute(AppRoute.DataBackup) },
                                ),
                            )
                        }
                    }
                    entry<AppRoute.Chat>(swipeDismiss = activeSwipeDismiss) {
                        RoutedShell(route = AppRoute.Chat, applyShellPadding = false) { shellPadding ->
                            AgentHomeScreen(
                                state = agentState.homeState,
                                modelPickerState = agentState.modelPickerState,
                                isBranching = agentState.isBranchingCurrentConversation,
                                conversationKey = agentState.conversationPaneState.selectedConversationId,
                                topInset = shellPadding.calculateTopPadding(),
                                onAction = { action ->
                                    when (action) {
                                        is AgentHomeAction.ReasoningEffortChanged ->
                                            agentState.updateReasoningEffort(action.effort)
                                        AgentHomeAction.CompactContext -> agentState.compactCurrentContext()
                                        AgentHomeAction.LoadEarlierMessages -> agentState.loadEarlierMessages()
                                        is AgentHomeAction.HistoryViewportChanged -> agentState.updateHistoryViewport(action.atLatest)
                                        AgentHomeAction.RetryConversationLoad -> agentState.retryConversationLoad()
                                        is AgentHomeAction.ModelSelected -> agentState.selectModel(action.modelId)
                                        is AgentHomeAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                        is AgentHomeAction.InterruptAndSubmitMessage -> { requestExecutionNotifications(); agentState.interruptAndSendCurrentMessage(action.text) }
                                        is AgentHomeAction.SteerQueuedMessage -> { requestExecutionNotifications(); agentState.steerQueuedMessage(action.id) }
                                        is AgentHomeAction.RecallQueuedMessage -> agentState.recallQueuedMessage(action.id, action.currentDraftText)
                                        is AgentHomeAction.RemoveQueuedMessage -> agentState.removeQueuedMessage(action.id)
                                        AgentHomeAction.StopRun -> agentState.stopCurrentRun()
                                        is AgentHomeAction.ImageAttached -> agentState.attachImage(action.uri)
                                        is AgentHomeAction.RemoveImage -> agentState.removePendingImage(action.id)
                                        is AgentHomeAction.FilesAttached -> agentState.attachFiles(action.uris)
                                        is AgentHomeAction.FolderAttached -> agentState.attachFolder(action.uri)
                                        is AgentHomeAction.FilePathAttached -> agentState.attachFilePath(action.path)
                                        is AgentHomeAction.RemoveFileReference ->
                                            agentState.removePendingFileReference(action.id)
                                        is AgentHomeAction.EditMessage -> agentState.beginMessageEdit(action.id)
                                        AgentHomeAction.CancelMessageEdit -> agentState.cancelMessageEdit()
                                        is AgentHomeAction.DeleteMessage -> {
                                            agentState.messageRevisionImpact(action.id)?.let { impact ->
                                                messageDeleteTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                            }
                                        }
                                        is AgentHomeAction.RegenerateMessage -> {
                                            val impact = agentState.messageRevisionImpact(action.id)
                                            uiScope.launch {
                                                val taskId = agentState.receiptTaskIdForMessage(action.id)
                                                val receipts = withContext(Dispatchers.IO) {
                                                    taskId?.let { id ->
                                                        AgentActionReceiptStore.list(context, taskId = id, limit = 5)
                                                            .filter {
                                                                it.domain == ai.xiaole.app.autonomy.AutonomyDomain.EXTERNAL_ACTIONS ||
                                                                    it.domain == ai.xiaole.app.autonomy.AutonomyDomain.PAYMENTS ||
                                                                    !it.reversible
                                                            }
                                                    }.orEmpty()
                                                }
                                                if (receipts.isNotEmpty()) {
                                                    messageRegenerateTarget = MessageMutationTarget(
                                                        messageId = action.id,
                                                        laterTurnCount = impact?.laterTurnCount ?: 0,
                                                        receipts = receipts,
                                                    )
                                                } else if (agentState.homeState.roleplay != null || impact?.laterTurnCount == 0) {
                                                    agentState.regenerateMessage(action.id)
                                                } else if (impact != null) {
                                                    messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                                }
                                            }
                                        }
                                        is AgentHomeAction.BranchConversation ->
                                            agentState.branchConversation(action.conversationId, action.messageId)
                                        is AgentHomeAction.SelectReplyCandidate -> agentState.selectReplyCandidate(action.id, action.index)
                                        AgentHomeAction.OpenTools -> pushRoute(AppRoute.Tools)
                                        AgentHomeAction.OpenSkills -> pushRoute(AppRoute.Skills)
                                        AgentHomeAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                        AgentHomeAction.OpenSystemEnhance -> pushRoute(AppRoute.SystemEnhance)
                                        AgentHomeAction.OpenSettings -> pushRoute(AppRoute.Settings)
                                        AgentHomeAction.OpenBrowser -> openConversationBrowser()
                                        AgentHomeAction.ExpandRunTrace -> Unit
                                    }
                                },
                                onDecisionAllow = agentState::allowChatDecision,
                                onDecisionReject = agentState::rejectChatDecision,
                                onDecisionRationale = { decision ->
                                    decisionQueue = listOf(
                                        DecisionQueueItem(
                                            decisionId = decision.decisionId,
                                            taskId = decision.taskId,
                                            runId = decision.runId,
                                            conversationId = agentState.conversationPaneState.selectedConversationId,
                                        ),
                                    )
                                    pushRoute(decisionQueue.single().route())
                                },
                                onDecisionModifyInstruction = { decision ->
                                    decisionQueue = listOf(
                                        DecisionQueueItem(
                                            decisionId = decision.decisionId,
                                            taskId = decision.taskId,
                                            runId = decision.runId,
                                            conversationId = agentState.conversationPaneState.selectedConversationId,
                                        ),
                                    )
                                    pushRoute(decisionQueue.single().route())
                                },
                                isLoadingConversation = agentState.isLoadingConversation,
                                conversationLoadFailed = agentState.conversationLoadFailed,
                                historyLoadState = agentState.historyLoadState,
                                isDrawerOpen = conversationPaneOpen,
                            )
                        }
                    }
                    entry<AppRoute.Browser> { route ->
                        // 保留已保存路由的恢复入口；新打开操作直接进入原生浏览器窗口。
                        LaunchedEffect(route) {
                            context.startActivity(AgentBrowserActivity.createIntent(context, route.sessionKey))
                            backStack.remove(route)
                            if (backStack.isEmpty()) backStack.add(AppRoute.Dashboard)
                        }
                    }
                    entry<AppRoute.Terminal>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { requestExecutionNotifications() }
                        RoutedShell(route = AppRoute.Terminal) {
                            TerminalEntryScreen(
                                terminalStore = appViewModel.terminalStore,
                                consoleStore = appViewModel.consoleStore,
                                onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                            )
                        }
                    }
                    entry<AppRoute.Tools>(swipeDismiss = activeSwipeDismiss) {
                        AgentToolsScreen(
                            state = toolsState,
                            onAction = { action ->
                                when (action) {
                                    AgentToolsAction.NavigateBack -> popRoute()
                                    AgentToolsAction.OpenBrowser -> openConversationBrowser()
                                    AgentToolsAction.OpenWebToolsSettings -> pushRoute(AppRoute.WebToolsSettings)
                                    AgentToolsAction.OpenImageGenSettings -> pushRoute(AppRoute.ImageGenSettings)
                                    AgentToolsAction.OpenEnhancements -> pushRoute(AppRoute.SystemEnhance)
                                    AgentToolsAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                }
                            },
                        )
                    }
                    entry<AppRoute.WebToolsSettings>(swipeDismiss = activeSwipeDismiss) {
                        WebToolsSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ImageGenSettings>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenSettingsScreen(
                            onBack = ::popRoute,
                            onOpenGallery = { pushRoute(AppRoute.ImageGenGallery) },
                        )
                    }
                    entry<AppRoute.ImageGenGallery>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenGalleryScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Subagents>(swipeDismiss = activeSwipeDismiss) {
                        SubagentSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.ConversationTitleSettings>(swipeDismiss = activeSwipeDismiss) {
                        ConversationTitleSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.AssistantOverlaySettings>(swipeDismiss = activeSwipeDismiss) {
                        AssistantOverlaySettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Skills>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            skills.refreshSkills()
                        }
                        AgentSkillsScreen(
                            state = skills.skillsState,
                            onAction = { action ->
                                when (action) {
                                    AgentSkillsAction.NavigateBack -> popRoute()
                                    is AgentSkillsAction.ImportZip -> skills.importSkillZip(action.uri)
                                    AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
                                    AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
                                    AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
                                    is AgentSkillsAction.ToggleSkill -> skills.toggleSkill(action.skillId, action.enabled)
                                    is AgentSkillsAction.DeleteSkill -> skills.deleteSkill(action.skillId)
                                    is AgentSkillsAction.ReinstallBuiltin -> skills.reinstallBuiltin(action.skillId)
                                }
                            },
                        )
                    }
                    entry<AppRoute.Characters>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            characterStore.loadLibrary()
                        }
                        CharacterLibraryScreen(characterStore, { if (navigator.current() == AppRoute.Characters) pushRoute(it) }, ::popRoute)
                    }
                    entry<AppRoute.CharacterDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadDetail(route.characterId)
                        }
                        CharacterDetailScreen(route.characterId, characterStore, { if (navigator.current() == route) pushRoute(it) }, ::popRoute) { binding, greeting ->
                            if (navigator.current() == route) {
                                agentState.startCharacterConversation(binding, greeting)
                                conversationPaneOpen = false
                                navigator.popToChat()
                                // 开始新故事直接呈现首页；重置导航呈现态，避免多层退栈扫过角色列表。
                                navigationResetKey++
                            }
                        }
                    }
                    entry<AppRoute.CharacterEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadEditor(route.characterId)
                        }
                        CharacterEditorScreen(route.characterId, characterStore, ::popRoute) { id ->
                            if (navigator.current() == route) navigator.replace(AppRoute.CharacterDetail(id))
                        }
                    }
                    entry<AppRoute.CharacterPersona>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            characterStore.loadPersona()
                        }
                        CharacterPersonaScreen(characterStore) {
                            if (navigator.current() == AppRoute.CharacterPersona) popRoute()
                        }
                    }
                    entry<AppRoute.CharacterMemory>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadMemory(route.characterId)
                        }
                        CharacterMemoryScreen(route.characterId, characterStore, ::popRoute)
                    }
                    entry<AppRoute.Permissions>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            permissionHealth.refreshPermissionHealth()
                        }
                        PermissionHealthScreen(
                            state = permissionHealth.permissionHealthState,
                            onAction = { action ->
                                when (action) {
                                    PermissionHealthAction.NavigateBack -> popRoute()
                                    is PermissionHealthAction.OpenItemAction -> {
                                        when (action.itemId) {
                                            LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
                                            "calendar" -> locationPermissionLauncher.launch(ai.xiaole.app.agent.device.CalendarPermissions.requested)
                                            "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                            "accessibility" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                                }
                                            }
                                            "overlay" -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            "background" -> {
                                                if (RootAccess.isGranted && Build.MANUFACTURER.lowercase() in setOf("oppo", "realme", "oneplus")) {
                                                    uiScope.launch(Dispatchers.IO) {
                                                        RootCommandGatewayAdapter().use {
                                                            it.execute(
                                                                "am start --user current -n " +
                                                                    "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity " +
                                                                    "--es title Xiaole --es pkgName ai.xiaole.app --es drainType APP",
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    runCatching {
                                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                                    }
                                                }
                                            }
                                            "app_list" -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            "location" -> {
                                                when (DeviceLocationProvider.accessState(context)) {
                                                    DeviceLocationProvider.AccessState.DENIED -> {
                                                        locationPermissionLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                            )
                                                        )
                                                    }
                                                    DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(
                                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                    Uri.parse("package:${context.packageName}")
                                                                )
                                                            )
                                                        }
                                                    }
                                                    DeviceLocationProvider.AccessState.DISABLED -> {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                                            )
                                                        }
                                                    }
                                                    DeviceLocationProvider.AccessState.AVAILABLE -> {
                                                        permissionHealth.refreshPermissionHealth()
                                                    }
                                                }
                                            }
                                            "notification_history" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                                }
                                            }
                                            "usage_access" -> {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                                }
                                            }
                                            "notifications" -> {
                                                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                                            }
                                            "root" -> pushRoute(AppRoute.SystemEnhance)
                                        }
                                    }
                                }
                            },
                        )
                    }
                    entry<AppRoute.SystemEnhance>(swipeDismiss = activeSwipeDismiss) {
                        SystemEnhanceScreen(
                            onAction = { action ->
                                when (action) {
                                    AgentSystemEnhanceAction.NavigateBack -> popRoute()
                                    AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                                    AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                                }
                            },
                        )
                    }
                    entry<AppRoute.Workspace>(swipeDismiss = activeSwipeDismiss) {
                        WorkspaceScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.Settings>(swipeDismiss = activeSwipeDismiss) {
                        SettingsScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.SpeechSettings>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSettingsScreen(
                            onBack = ::popRoute,
                            onNavigate = { route -> pushRoute(route) },
                        )
                    }
                    entry<AppRoute.SpeechRecognition>(swipeDismiss = activeSwipeDismiss) {
                        SpeechRecognitionScreen(
                            onBack = ::popRoute,
                            onOpenOss = { pushRoute(AppRoute.SpeechOss) },
                        )
                    }
                    entry<AppRoute.SpeechSynthesis>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSynthesisScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.SpeechOss>(swipeDismiss = activeSwipeDismiss) {
                        SpeechOssScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.AppearanceSettings>(swipeDismiss = activeSwipeDismiss) {
                        AppearanceSettingsScreen(onBack = ::popRoute)
                    }
                    entry<AppRoute.DataBackup>(swipeDismiss = activeSwipeDismiss) {
                        DataBackupScreen(
                            context = context,
                            onBack = ::popRoute,
                            onExport = agentState::exportBackup,
                            onImport = agentState::importBackup,
                        )
                    }
                    entry<AppRoute.Memory>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            memory.refreshMemory()
                        }
                        AgentMemoryScreen(
                            state = memory.memoryState,
                            onOpenAllFacts = { pushRoute(AppRoute.CompanionPersonMemory) },
                            onAction = { action ->
                                when (action) {
                                    AgentMemoryAction.NavigateBack -> popRoute()
                                    is AgentMemoryAction.ToggleEnabled -> memory.setMemoryEnabled(action.enabled)
                                    is AgentMemoryAction.DraftChanged -> memory.updateMemoryDraft(action.content)
                                    AgentMemoryAction.Save -> memory.saveMemory()
                                    AgentMemoryAction.Clear -> memory.clearMemory()
                                    AgentMemoryAction.Summarize -> memory.summarizeNow()
                                    is AgentMemoryAction.ForgetStructuredFact ->
                                        memory.forgetStructuredFact(action.atomId, action.revision)
                                    is AgentMemoryAction.ConfigureExternalSource ->
                                        memory.configureExternalSource(action.type, action.enabled, action.autoAccept)
                                    AgentMemoryAction.SyncExternalSources -> memory.syncExternalSources()
                                    is AgentMemoryAction.ForgetExternalSource -> memory.forgetExternalSource(action.sourceId)
                                    AgentMemoryAction.ForgetExternalAdapter -> memory.forgetExternalAdapter()
                                    AgentMemoryAction.EditPerson -> memory.editPerson()
                                    AgentMemoryAction.CancelPersonEdit -> memory.cancelPersonEdit()
                                    is AgentMemoryAction.PersonNameChanged -> memory.updatePersonName(action.value)
                                    is AgentMemoryAction.PersonAddressChanged -> memory.updatePersonAddress(action.value)
                                    is AgentMemoryAction.PersonRelationChanged -> memory.updatePersonRelation(action.value)
                                    is AgentMemoryAction.PersonNoteChanged -> memory.updatePersonNote(action.value)
                                    is AgentMemoryAction.PersonWeightChanged -> memory.updatePersonWeight(action.value)
                                    AgentMemoryAction.SavePerson -> memory.savePerson()
                                    is AgentMemoryAction.ExportTo -> memory.exportTo(action.uri)
                                    is AgentMemoryAction.ImportFrom -> memory.importFrom(action.uri)
                                    is AgentMemoryAction.ExportAuditTo -> memory.exportAuditTo(action.uri)
                                    AgentMemoryAction.ClearAudit -> memory.clearAudit()
                                    is AgentMemoryAction.AcceptProposal -> memory.acceptProposal(action.proposalId)
                                    is AgentMemoryAction.RejectProposal -> memory.rejectProposal(action.proposalId)
                                    AgentMemoryAction.DismissNotice -> memory.dismissMemoryNotice()
                                }
                            },
                        )
                    }
                    entry<AppRoute.CompanionLife>(swipeDismiss = activeSwipeDismiss) {
                        CompanionLifeScreen(
                            state = companionLife.lifeState,
                            onRefresh = companionLife::refresh,
                            onAction = { action ->
                                when (action) {
                                    CompanionLifeAction.NavigateBack -> popRoute()
                                    is CompanionLifeAction.TogglePlan -> companionLife.togglePlan(action.planId)
                                    CompanionLifeAction.WriteJournal -> companionLife.writeJournalNow()
                                    CompanionLifeAction.DismissNotice -> companionLife.dismissNotice()
                                }
                            },
                        )
                    }
                    entry<AppRoute.CompanionRelationships>(swipeDismiss = activeSwipeDismiss) {
                        CompanionRelationshipScreen(
                            state = companionRelationships.relationshipState,
                            onRefresh = companionRelationships::refresh,
                            onAction = { action ->
                                when (action) {
                                    CompanionRelationshipAction.NavigateBack -> popRoute()
                                    is CompanionRelationshipAction.NicknameChanged ->
                                        companionRelationships.updateNickname(action.value)
                                    is CompanionRelationshipAction.RelationChanged ->
                                        companionRelationships.updateRelation(action.value)
                                    is CompanionRelationshipAction.InteractionChanged ->
                                        companionRelationships.updateInteraction(action.value)
                                    is CompanionRelationshipAction.BoundaryChanged ->
                                        companionRelationships.updateBoundary(action.value)
                                    is CompanionRelationshipAction.BirthdayChanged ->
                                        companionRelationships.updateBirthday(action.value)
                                    CompanionRelationshipAction.SaveProfile -> companionRelationships.saveProfile()
                                    is CompanionRelationshipAction.AnniversaryLabelChanged ->
                                        companionRelationships.updateAnniversaryLabel(action.value)
                                    is CompanionRelationshipAction.AnniversaryDateChanged ->
                                        companionRelationships.updateAnniversaryDate(action.value)
                                    CompanionRelationshipAction.AddAnniversary ->
                                        companionRelationships.addAnniversary()
                                    CompanionRelationshipAction.SendProactive ->
                                        companionRelationships.sendProactive()
                                    is CompanionRelationshipAction.ToggleProactive ->
                                        companionRelationships.setProactiveEnabled(action.enabled)
                                    is CompanionRelationshipAction.ProactiveIntensityChanged ->
                                        companionRelationships.setProactiveIntensity(action.intensity)
                                    is CompanionRelationshipAction.ToggleInAppDelivery ->
                                        companionRelationships.setInAppDelivery(action.enabled)
                                    is CompanionRelationshipAction.ToggleVoiceDelivery ->
                                        companionRelationships.setVoiceDelivery(action.enabled)
                                    CompanionRelationshipAction.DismissNotice ->
                                        companionRelationships.dismissNotice()
                                }
                            },
                        )
                    }
                    entry<AppRoute.CompanionPersonMemory>(swipeDismiss = activeSwipeDismiss) {
                        CompanionPersonMemoryScreen(
                            state = companionPersonMemory.state,
                            onRefresh = companionPersonMemory::refresh,
                            onAction = { action ->
                                when (action) {
                                    CompanionPersonMemoryAction.NavigateBack -> popRoute()
                                    is CompanionPersonMemoryAction.MergePerson ->
                                        companionPersonMemory.mergePerson(action.userId)
                                    is CompanionPersonMemoryAction.RecallQueryChanged ->
                                        companionPersonMemory.updateRecallQuery(action.value)
                                    CompanionPersonMemoryAction.RunRecall ->
                                        companionPersonMemory.runRecall()
                                    is CompanionPersonMemoryAction.Forget ->
                                        companionPersonMemory.forget(action.atomId, action.revision)
                                    CompanionPersonMemoryAction.DismissNotice ->
                                        companionPersonMemory.dismissNotice()
                                }
                            },
                        )
                    }
                    entry<AppRoute.LinuxEnvironment>(swipeDismiss = activeSwipeDismiss) {
                        LinuxEnvironmentScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.SharedFolders>(swipeDismiss = activeSwipeDismiss) {
                        SharedFoldersScreen(
                            context = context,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.LinuxFiles>(swipeDismiss = activeSwipeDismiss) { route ->
                        LinuxFilesScreen(
                            context = context,
                            distribution = route.distribution,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ModelProviders>(swipeDismiss = activeSwipeDismiss) {
                        ModelProviderListScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.CommunityCatalog>(swipeDismiss = activeSwipeDismiss) {
                        CommunityCatalogScreen(
                            store = communityCatalogStore,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.CommunityCatalogProvider>(swipeDismiss = activeSwipeDismiss) { route ->
                        CommunityCatalogProviderScreen(
                            catalogId = route.catalogId,
                            store = communityCatalogStore,
                            onImported = { providerId -> navigator.replace(AppRoute.ModelProviderDetail(providerId)) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.McpServers>(swipeDismiss = activeSwipeDismiss) {
                        McpServersScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.McpServerDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        McpServerDetailScreen(
                            serverId = route.serverId,
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ScheduledTasks>(swipeDismiss = activeSwipeDismiss) {
                        ScheduledTasksScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.TaskDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        TaskDetailScreen(
                            taskId = route.sourceTaskId,
                            onNavigate = { target -> pushRoute(target) },
                            onOpenRun = { run, task, isLive ->
                                val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
                                    ?: return@TaskDetailScreen
                                uiScope.launch {
                                    val opened = agentState.openScheduledTaskRun(
                                        runId = run.id,
                                        archiveConversationKey = archiveKey,
                                        taskTitle = task.name,
                                        taskPrompt = task.prompt,
                                        isRunning = isLive,
                                    )
                                    if (opened) {
                                        focusManager.clearFocus()
                                        conversationPaneOpen = false
                                        navigator.popToChat()
                                        navigationResetKey++
                                    } else {
                                        Toast.makeText(
                                            context,
                                            resources.getString(R.string.ui_misc_scheduled_run_no_conversation),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                            onOpenDecision = { run ->
                                val decisionId = run.pendingDecisionId ?: return@TaskDetailScreen
                                decisionQueue = listOf(
                                    DecisionQueueItem(decisionId = decisionId, taskId = run.taskId, runId = run.id),
                                )
                                pushRoute(decisionQueue.single().route())
                            },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.DecisionDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        val chatDecision = agentState.homeState.decisions
                            .firstOrNull { it.decisionId == route.decisionId }
                        val decision by produceState<DecisionUiState?>(
                            initialValue = chatDecision,
                            route,
                            navigationResetKey,
                        ) {
                            if (chatDecision != null) {
                                value = chatDecision
                            } else {
                                value = withContext(Dispatchers.IO) {
                                    AgentRunCheckpointStore
                                        .pendingDecisionCheckpoint(context, route.runId)
                                        ?.decision
                                        ?.toDecisionUiState()
                                }
                            }
                        }
                        val current = decision
                        if (current == null) {
                            LaunchedEffect(route) { popRoute() }
                        } else {
                            val queueIndex = decisionQueue
                                .indexOfFirst { it.decisionId == current.decisionId }
                                .coerceAtLeast(0)
                            fun advanceDecisionQueue() {
                                val remaining = decisionQueue.filterNot {
                                    it.decisionId == current.decisionId
                                }
                                decisionQueue = remaining
                                val next = remaining.firstOrNull()
                                if (next != null) {
                                    navigator.replace(next.route())
                                } else {
                                    popRoute()
                                }
                            }
                            fun resolveScheduled(outcome: DecisionOutcome) {
                                val onReject = when (current.onReject) {
                                    DecisionOnRejectUi.END_RUN -> OnReject.END_RUN
                                    DecisionOnRejectUi.SKIP_ACTION -> OnReject.SKIP_ACTION
                                }
                                uiScope.launch {
                                    val accepted = withContext(Dispatchers.IO) {
                                        val resolution = DecisionResolution(
                                            decisionId = current.decisionId,
                                            outcome = outcome,
                                            resolvedAt = System.currentTimeMillis(),
                                        )
                                        AgentRunCheckpointStore.resolvePendingDecision(
                                            context = context,
                                            runId = current.runId,
                                            resolution = resolution,
                                        ) to ScheduledDecisionFlow.onDecisionResolved(outcome, onReject)
                                    }
                                    val (persisted, flowAction) = accepted
                                    if (!persisted) {
                                        Toast.makeText(
                                            context,
                                            resources.getString(R.string.ui2_decision_write_failed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        return@launch
                                    }
                                    withContext(Dispatchers.IO) {
                                        if (route.conversationId == null) {
                                            ScheduledTaskRepository.applyDecisionResolution(
                                                runId = current.runId,
                                                action = flowAction,
                                                context = context,
                                            )
                                            val active = AgentRuntimeClient(context, AndroidAgentLogger)
                                                .queryActiveRuns()
                                            val stillExecuting = active is AgentRuntimeClient.ActiveRunsQuery.Known &&
                                                current.runId in active.runIds
                                            if (!stillExecuting) {
                                                // 裁决已落盘但执行端不在：不能显示“运行中”，按副作用未知处理。
                                                ScheduledTaskRepository.markRunUnknownResult(
                                                    runId = current.runId,
                                                    context = context,
                                                )
                                            }
                                            stillExecuting
                                        } else {
                                            true
                                        }
                                    }.let { stillExecuting ->
                                        if (!stillExecuting) {
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.ui2_decision_resume_unavailable),
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                    PendingDecisionNotificationCenter.resolve(context, current.decisionId)
                                    advanceDecisionQueue()
                                }
                            }
                            DecisionDetailScreen(
                                decision = current,
                                position = (queueIndex + 1).coerceAtMost(decisionQueue.size.coerceAtLeast(1)),
                                total = decisionQueue.size.coerceAtLeast(1),
                                onAllow = {
                                    if (chatDecision != null) {
                                        agentState.allowChatDecision(current)
                                        advanceDecisionQueue()
                                    } else {
                                        resolveScheduled(DecisionOutcome.ALLOW)
                                    }
                                },
                                onReject = {
                                    if (chatDecision != null) {
                                        agentState.rejectChatDecision(current)
                                        advanceDecisionQueue()
                                    } else {
                                        resolveScheduled(DecisionOutcome.REJECT)
                                    }
                                },
                                onBack = ::popRoute,
                            )
                        }
                    }
                    entry<AppRoute.ScheduledTaskEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        ScheduledTaskEditorScreen(
                            taskId = route.taskId,
                            presetId = route.presetId,
                            onSaved = { savedId ->
                                if (route.taskId.isNullOrBlank()) {
                                    navigator.replace(AppRoute.TaskDetail("scheduled_task", savedId))
                                } else {
                                    popRoute()
                                }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    entry<AppRoute.ModelProviderDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            providerId = route.providerId,
                            onBack = ::popRoute
                        )
                    }
                    entry<AppRoute.ModelProviderNew>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            newType = route.providerType,
                            onBack = ::popRoute
                        )
                    }
            }
        }
    }

    val sceneBackdrop = currentGlassOverlayBackdrop()
    var retainedNotice by remember { mutableStateOf<String?>(null) }
    characterStore.notice?.let { retainedNotice = it }
    GlassDialog(
        show = characterStore.notice != null,
        backdrop = sceneBackdrop,
        title = stringResource(R.string.conversation_dock_characters),
        summary = retainedNotice,
        onDismissRequest = characterStore::dismissNotice,
        onDismissFinished = { if (characterStore.notice == null) retainedNotice = null },
    ) {
        GlassDialogButton(
            onClick = characterStore::dismissNotice,
            role = GlassDialogButtonRole.Normal,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.ui_misc_got_it),
                style = MiuixTheme.textStyles.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    var retainedRename by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    conversationRenameTarget?.let { retainedRename = it }
    val renameInputState = remember(retainedRename?.id) {
        TextFieldState(retainedRename?.title.orEmpty())
    }
    GlassDialog(
        show = conversationRenameTarget != null,
        backdrop = sceneBackdrop,
        title = stringResource(R.string.conversation_rename_title),
        onDismissRequest = { conversationRenameTarget = null },
        onDismissFinished = { if (conversationRenameTarget == null) retainedRename = null },
    ) {
        Column {
            GlassTextField(
                state = renameInputState,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.conversation_rename_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            DialogActions(
                confirmText = stringResource(R.string.action_save),
                confirmEnabled = renameInputState.text.isNotBlank() && retainedRename != null,
                onCancel = { conversationRenameTarget = null },
                onConfirm = {
                    retainedRename?.let { conversation ->
                        agentState.renameConversation(conversation.id, renameInputState.text.toString())
                    }
                    conversationRenameTarget = null
                },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }

    var retainedDelete by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    conversationDeleteTarget?.let { retainedDelete = it }
    val deleteMessage = stringResource(
        if (retainedDelete?.isActiveRun == true) {
            R.string.conversation_stop_and_delete_message
        } else {
            R.string.conversation_delete_message
        },
    )
    val deleteConfirmText = stringResource(
        if (retainedDelete?.isActiveRun == true) {
            R.string.conversation_stop_and_delete
        } else {
            R.string.action_delete
        },
    )
    GlassDialog(
        show = conversationDeleteTarget != null,
        backdrop = sceneBackdrop,
        title = stringResource(R.string.conversation_delete_title),
        summary = deleteMessage,
        onDismissRequest = { conversationDeleteTarget = null },
        onDismissFinished = { if (conversationDeleteTarget == null) retainedDelete = null },
    ) {
        DialogActions(
            confirmText = deleteConfirmText,
            destructive = true,
            onCancel = { conversationDeleteTarget = null },
            onConfirm = {
                retainedDelete?.let { conversation ->
                    if ((backStack.lastOrNull() as? AppRoute.Browser)?.sessionKey == conversation.id) {
                        navigator.popToChat()
                    }
                    agentState.deleteConversation(conversation.id)
                }
                conversationDeleteTarget = null
            },
        )
    }

    var retainedDeleteMessage by remember { mutableStateOf<MessageMutationTarget?>(null) }
    messageDeleteTarget?.let { retainedDeleteMessage = it }
    val deleteMessageSummary = retainedDeleteMessage?.let { target ->
        if (target.laterTurnCount == 0) {
            stringResource(R.string.conversation_delete_message_body)
        } else {
            pluralStringResource(
                R.plurals.conversation_delete_later_turns,
                target.laterTurnCount,
                target.laterTurnCount,
            )
        }
    }
    GlassDialog(
        show = messageDeleteTarget != null,
        backdrop = sceneBackdrop,
        title = stringResource(R.string.conversation_delete_message_title),
        summary = deleteMessageSummary,
        onDismissRequest = { messageDeleteTarget = null },
        onDismissFinished = { if (messageDeleteTarget == null) retainedDeleteMessage = null },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onCancel = { messageDeleteTarget = null },
            onConfirm = {
                retainedDeleteMessage?.let { target ->
                    agentState.deleteMessageTurn(target.messageId)
                }
                messageDeleteTarget = null
            },
        )
    }

    var retainedRegenerate by remember { mutableStateOf<MessageMutationTarget?>(null) }
    messageRegenerateTarget?.let { retainedRegenerate = it }
    val regenerateSummary = retainedRegenerate?.let { target ->
        buildString {
            append(
                if (target.laterTurnCount == 0) {
                    stringResource(R.string.conversation_regenerate_current_turn)
                } else {
                    pluralStringResource(
                        R.plurals.conversation_regenerate_later_turns,
                        target.laterTurnCount,
                        target.laterTurnCount,
                    )
                },
            )
            if (target.receipts.isNotEmpty()) {
                append("\n\n")
                append(stringResource(R.string.ui2_rerun_receipts_message, target.receipts.size))
                target.receipts.forEach { receipt ->
                    append('\n')
                    append("• ")
                    append(receipt.summary.take(140))
                }
                append("\n\n")
                append(stringResource(R.string.ui2_rerun_receipts_note))
            }
        }
    }
    GlassDialog(
        show = messageRegenerateTarget != null,
        backdrop = sceneBackdrop,
        title = stringResource(R.string.conversation_regenerate_title),
        summary = regenerateSummary,
        onDismissRequest = { messageRegenerateTarget = null },
        onDismissFinished = { if (messageRegenerateTarget == null) retainedRegenerate = null },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.action_regenerate),
            destructive = true,
            onCancel = { messageRegenerateTarget = null },
            onConfirm = {
                retainedRegenerate?.let { target ->
                    agentState.regenerateMessage(target.messageId)
                }
                messageRegenerateTarget = null
            },
        )
    }
}

private val CorePermissionAttentionIds = setOf(
    "background",
    "overlay",
    "accessibility",
    "notifications",
)

private data class MessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
    val receipts: List<AgentActionReceipt> = emptyList(),
)

private data class DecisionQueueItem(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val conversationId: String? = null,
) {
    fun route(): AppRoute.DecisionDetail = AppRoute.DecisionDetail(
        decisionId = decisionId,
        taskId = taskId,
        runId = runId,
        conversationId = conversationId,
    )
}
