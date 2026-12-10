package ai.xiaole.app.ui.app

import ai.xiaole.app.ui.design.ToastKind
import ai.xiaole.app.ui.design.LumenToast
import ai.xiaole.app.agent.rootworker.RootCommandGatewayAdapter
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.archive.AgentRuntimeResultStore
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceiptStore
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.autonomy.AutonomyPolicyStoreProvider
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import ai.xiaole.app.BuildConfig
import ai.xiaole.app.R
import ai.xiaole.app.agent.device.BoundedRootCommandExecutor
import ai.xiaole.app.agent.device.DeviceLocationProvider
import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.rootworker.RootWorkerRuntime
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.DecisionResolution
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.PendingDecisionNotificationCenter
import ai.xiaole.app.agent.scheduler.ScheduledDecisionFlow
import ai.xiaole.app.ui.components.decision.DecisionOnRejectUi
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.components.decision.toDecisionUiState
import ai.xiaole.app.ui.screens.taskdetail.DecisionSheet
import ai.xiaole.app.ui.screens.voice.SpeechScreen
import ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreen
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskEditorScreen
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.data.repository.RuntimeConfigRepository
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
import ai.xiaole.app.ui.model.AgentMemoryAction
import ai.xiaole.app.ui.model.CompanionLifeAction
import ai.xiaole.app.ui.model.CompanionPersonMemoryAction
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.AgentSkillsAction
import ai.xiaole.app.ui.model.ConversationSummaryUi
import ai.xiaole.app.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import ai.xiaole.app.ui.model.diagnosticPermissionTarget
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
import ai.xiaole.app.ui.screens.home.AgentHomeScreen
import ai.xiaole.app.ui.screens.dashboard.AutonomyPolicyScreen
import ai.xiaole.app.ui.screens.inbox.TaskInboxScreen
import ai.xiaole.app.ui.screens.dashboard.CapabilityCatalogScreen
import ai.xiaole.app.ui.screens.dashboard.CapabilityDetailScreen
import ai.xiaole.app.ui.screens.dashboard.buildCapabilityCards
import ai.xiaole.app.ui.screens.dashboard.capabilityGrantStore
import ai.xiaole.app.ui.screens.mcp.McpServerDetailScreen
import ai.xiaole.app.ui.screens.mcp.McpServersScreen
import ai.xiaole.app.ui.screens.memory.AgentMemoryScreen
import ai.xiaole.app.ui.screens.companion.CompanionLifeScreen
import ai.xiaole.app.ui.screens.companion.CompanionPersonMemoryScreen
import ai.xiaole.app.ui.screens.companion.CompanionOverviewScreen
import ai.xiaole.app.ui.screens.companion.CompanionRelationshipScreen
import ai.xiaole.app.ui.screens.diagnostics.SystemHealthScreen
import ai.xiaole.app.ui.screens.settings.ModelAssignmentScreen
import ai.xiaole.app.ui.screens.skills.AgentSkillsScreen
import ai.xiaole.app.ui.screens.subagent.SubagentSettingsScreen
import ai.xiaole.app.ui.screens.terminal.LinuxEnvironmentScreen
import ai.xiaole.app.ui.screens.terminal.LinuxFilesScreen
import ai.xiaole.app.ui.screens.terminal.SharedFoldersScreen
import ai.xiaole.app.ui.screens.terminal.TerminalEntryScreen
import ai.xiaole.app.ui.screens.terminal.WorkspaceScreen
import ai.xiaole.app.ui.screens.imagegen.ImageGenGalleryScreen
import ai.xiaole.app.ui.screens.imagegen.ImageGenSettingsScreen
import ai.xiaole.app.ui.screens.tools.WebToolsSettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import ai.xiaole.app.data.repository.ProviderRepository
import ai.xiaole.app.ui.screens.onboarding.OnboardingPrefs
import ai.xiaole.app.ui.screens.onboarding.OnboardingOverlay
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
import ai.xiaole.app.ui.state.TaskInboxProjection
import ai.xiaole.app.ui.state.TaskInboxSource
import ai.xiaole.app.ui.state.toTaskDetailRoute
import ai.xiaole.app.ui.model.TaskDetailUiState
import ai.xiaole.app.ui.state.loadTaskInbox
import ai.xiaole.app.ui.state.loadTaskDetail
import ai.xiaole.app.ui.state.restoreTaskDecisionNotifications
import ai.xiaole.app.ui.state.ConversationMarkdownExporter
import ai.xiaole.app.ui.state.buildToolsState
import ai.xiaole.app.ui.state.rememberDeviceCapabilities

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
    val backStack = key("chat-root-navigation-v1") { rememberNavBackStack<AppRoute>(AppRoute.Chat) }
    val navigator = remember(backStack) { AgentNavigator(backStack) }
    var decisionQueue by remember { mutableStateOf<List<DecisionQueueItem>>(emptyList()) }
    var activeDecision by remember { mutableStateOf<DecisionQueueItem?>(null) }
    LaunchedEffect(openSpeechSettings) {
        if (openSpeechSettings) {
            navigator.onDeepLink(AppRoute.SpeechSettings)
            onSpeechSettingsOpened()
        }
    }
    LaunchedEffect(openTerminal) {
        if (openTerminal) {
            navigator.onDeepLink(AppRoute.Terminal)
            onTerminalOpened()
        }
    }
    LaunchedEffect(requestedDecision) {
        val request = requestedDecision ?: return@LaunchedEffect
        decisionQueue = listOf(
            DecisionQueueItem(
                decisionId = request.decisionId,
                taskId = request.taskId,
                runId = request.runId,
                conversationId = request.conversationId,
            ),
        )
        navigator.onDeepLink(AppRoute.Tasks())
        activeDecision = decisionQueue.single()
        onDecisionOpened()
    }
    var navigationResetKey by rememberSaveable { mutableIntStateOf(0) }
    val appViewModel = viewModel<AgentAppViewModel>()
    val agentState = appViewModel.state
    val scheduledTasks by remember(context) {
        ScheduledTaskRepository.observeTasks(context)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    var inboxRefresh by remember { mutableIntStateOf(0) }
    val currentRoute = backStack.lastOrNull()
    var inboxPoll by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentRoute) {
        if (currentRoute is AppRoute.Tasks) {
            while (isActive) {
                delay(2_000L)
                inboxPoll++
            }
        }
    }
    val inboxTasks by produceState(
        initialValue = emptyList<TaskInboxTask>(),
        scheduledTasks,
        agentState.conversationPaneState,
        inboxRefresh,
        inboxPoll,
        currentRoute is AppRoute.Tasks,
    ) {
        value = loadTaskInbox(context, scheduledTasks, agentState.conversationTitlesSnapshot())
    }
    val inbox = remember(inboxTasks) { TaskInboxProjection.build(inboxTasks) }
    LaunchedEffect(inboxRefresh, currentRoute is AppRoute.Tasks) {
        restoreTaskDecisionNotifications(context)
    }
    LaunchedEffect(Unit) {
        PendingDecisionNotificationCenter.changes.collect { inboxRefresh++ }
    }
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
    val companionStudio = appViewModel.companionStudio
    val permissionHealth = appViewModel.permissionHealth
    val rootState by RootAccess.state.collectAsStateWithLifecycle()
    val runtimeCapabilities = rememberDeviceCapabilities().tools.copy(rootAvailable = rootState.isGranted)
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
                inboxRefresh++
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
                LumenToast.show(context, R.string.conversation_exported, ToastKind.Info)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LumenToast.show(context, R.string.conversation_export_failed, ToastKind.Error)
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
        navigator.onDeepLink(AppRoute.TaskDetail("scheduled_task", taskId))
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

    fun dispatchPermissionItemAction(itemId: String) {
        when (itemId) {
            LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
            "calendar" -> locationPermissionLauncher.launch(ai.xiaole.app.agent.device.CalendarPermissions.requested)
            "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            "accessibility" -> runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            "overlay" -> runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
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
            "app_list" -> runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            }
            "location" -> when (DeviceLocationProvider.accessState(context)) {
                DeviceLocationProvider.AccessState.DENIED -> locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ),
                )
                DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
                DeviceLocationProvider.AccessState.DISABLED -> runCatching {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
                DeviceLocationProvider.AccessState.AVAILABLE -> permissionHealth.refreshPermissionHealth()
            }
            "notification_history" -> runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            "usage_access" -> runCatching {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            "notifications" -> context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
            "root" -> RootAccess.request(context)
        }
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
            onOpenCapabilities = { pushRoute(AppRoute.Capabilities) },
            onOpenSkills = { pushRoute(AppRoute.Skills) },
            onOpenTaskInbox = { pushRoute(AppRoute.Tasks()) },
            taskAttentionCount = inbox.attentionCount,
            onOpenCharacters = { pushRoute(AppRoute.Characters) },
            onOpenCompanion = { pushRoute(AppRoute.CompanionOverview) },
            onOpenPermissions = { pushRoute(AppRoute.SystemHealth) },
            onOpenSettings = { pushRoute(AppRoute.Settings) },
            onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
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
                    entry<AppRoute.Tasks>(swipeDismiss = activeSwipeDismiss) { route ->
                        TaskInboxScreen(
                            tasks = inboxTasks,
                            initialSegment = route.segment,
                            onNavigate = { pushRoute(it) },
                            onBack = ::popRoute,
                            onOpenTask = { item -> pushRoute(item.toTaskDetailRoute()) },
                            onOpenDecision = { item ->
                                val decisionId = item.pendingDecisionId ?: return@TaskInboxScreen
                                val runId = item.runId
                                if (runId == null) {
                                    pushRoute(AppRoute.TaskDetail(item.source.sourceType, item.id))
                                } else {
                                    val queue = inbox.decisionQueue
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
                                    activeDecision = queue.getOrNull(index) ?: DecisionQueueItem(
                                        decisionId = decisionId,
                                        taskId = item.id,
                                        runId = runId,
                                        conversationId = item.conversationId,
                                    )
                                }
                            },
                            onCreateScheduled = { pushRoute(AppRoute.ScheduledTaskEditor()) },
                        )
                    }
                    entry<AppRoute.Capabilities>(swipeDismiss = activeSwipeDismiss) {
                        CapabilityCatalogScreen(
                            groups = toolsState.groups,
                            grants = capabilityGrantStore(context),
                            onOpenCapability = { pushRoute(AppRoute.CapabilityDetail(it)) },
                            onBack = ::popRoute,
                        )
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
                                runtimeCapabilities = runtimeCapabilities,
                                onBack = ::popRoute,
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
                                        AgentHomeAction.OpenCapabilities -> pushRoute(AppRoute.Capabilities)
                                        AgentHomeAction.OpenSkills -> pushRoute(AppRoute.Skills)
                                        AgentHomeAction.OpenPermissions -> pushRoute(AppRoute.SystemHealth)
                                        AgentHomeAction.OpenSystemEnhance -> pushRoute(AppRoute.SystemHealth)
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
                                    activeDecision = decisionQueue.single()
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
                                    activeDecision = decisionQueue.single()
                                },
                                isLoadingConversation = agentState.isLoadingConversation,
                                conversationLoadFailed = agentState.conversationLoadFailed,
                                historyLoadState = agentState.historyLoadState,
                                isDrawerOpen = conversationPaneOpen,
                            )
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
                    entry<AppRoute.ModelAssignment>(swipeDismiss = activeSwipeDismiss) {
                        ModelAssignmentScreen(onBack = ::popRoute)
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
                    entry<AppRoute.SystemHealth>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            permissionHealth.refreshPermissionHealth()
                        }
                        SystemHealthScreen(
                            permissions = permissionHealth.permissionHealthState.items,
                            root = rootState,
                            worker = RootWorkerRuntime.get()?.diagnosticsStatus(),
                            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            onBack = ::popRoute,
                            onRefresh = {
                                RootAccess.refresh(context)
                                permissionHealth.refreshPermissionHealth()
                            },
                            onOpenPermission = { id ->
                                if (diagnosticPermissionTarget(id) != null) {
                                    dispatchPermissionItemAction(id)
                                }
                            },
                            onRequestRoot = { RootAccess.request(context) },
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
                        SpeechScreen(onBack = ::popRoute)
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
                            memory.refreshScopeAvailability()
                            memory.refreshMemory()
                        }
                        AgentMemoryScreen(
                            state = memory.memoryState,
                            onOpenAllFacts = { pushRoute(AppRoute.CompanionPersonMemory) },
                            onAction = { action ->
                                when (action) {
                                    AgentMemoryAction.NavigateBack -> popRoute()
                                    is AgentMemoryAction.SelectScope -> memory.selectScope(action.scope)
                                    is AgentMemoryAction.ToggleEnabled -> memory.setMemoryEnabled(action.enabled)
                                    is AgentMemoryAction.DraftChanged -> memory.updateMemoryDraft(action.content)
                                    AgentMemoryAction.Save -> memory.saveMemory()
                                    AgentMemoryAction.Clear -> memory.clearMemory()
                                    AgentMemoryAction.Summarize -> memory.summarizeNow()
                                    AgentMemoryAction.MaintainMemory -> memory.runMemoryDecay()
                                    is AgentMemoryAction.ForgetStructuredFact ->
                                        memory.forgetStructuredFact(action.atomId, action.revision)
                                    is AgentMemoryAction.SearchMemory -> memory.searchMemory(action.query)
                                    is AgentMemoryAction.SetMemoryDomainEnabled ->
                                        memory.setMemoryDomainEnabled(action.domain, action.enabled)
                                    is AgentMemoryAction.ToggleLayeredRecall -> memory.setLayeredRecallEnabled(action.enabled)
                                    is AgentMemoryAction.CorrectStructuredFact ->
                                        memory.correctStructuredFact(action.atomId, action.revision, action.text)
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
                    entry<AppRoute.CompanionOverview>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            companionLife.refresh()
                            companionRelationships.refresh()
                            companionPersonMemory.refresh()
                            companionStudio.refresh()
                        }
                        CompanionOverviewScreen(
                            life = companionLife.lifeState,
                            relationship = companionRelationships.relationshipState,
                            people = companionPersonMemory.state,
                            studio = companionStudio.state,
                            onNavigate = ::pushRoute,
                            onBack = ::popRoute,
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
                                    is CompanionRelationshipAction.QuietStartChanged ->
                                        companionRelationships.setQuietHours(
                                            action.hour,
                                            companionRelationships.relationshipState.quietEndHour,
                                        )
                                    is CompanionRelationshipAction.QuietEndChanged ->
                                        companionRelationships.setQuietHours(
                                            companionRelationships.relationshipState.quietStartHour,
                                            action.hour,
                                        )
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
                                    is CompanionPersonMemoryAction.QueryChanged ->
                                        companionPersonMemory.updateQuery(action.value)
                                    is CompanionPersonMemoryAction.SortChanged ->
                                        companionPersonMemory.setSort(action.sort)
                                    is CompanionPersonMemoryAction.SelectPerson ->
                                        companionPersonMemory.selectPerson(action.userId)
                                    CompanionPersonMemoryAction.ClosePerson ->
                                        companionPersonMemory.closePerson()
                                    is CompanionPersonMemoryAction.NameChanged ->
                                        companionPersonMemory.updateDraftName(action.value)
                                    is CompanionPersonMemoryAction.AddressChanged ->
                                        companionPersonMemory.updateDraftAddress(action.value)
                                    is CompanionPersonMemoryAction.RelationChanged ->
                                        companionPersonMemory.updateDraftRelation(action.value)
                                    is CompanionPersonMemoryAction.NoteChanged ->
                                        companionPersonMemory.updateDraftNote(action.value)
                                    is CompanionPersonMemoryAction.WeightChanged ->
                                        companionPersonMemory.updateDraftWeight(action.weight)
                                    CompanionPersonMemoryAction.SavePerson ->
                                        companionPersonMemory.savePerson()
                                    CompanionPersonMemoryAction.ReturnWeightToAuto ->
                                        companionPersonMemory.returnWeightToAuto()
                                    CompanionPersonMemoryAction.RemoveCard ->
                                        companionPersonMemory.removeCard()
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
                    entry<AppRoute.TaskDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        val detailRevision = remember(route.sourceType, route.sourceTaskId, route.runId) {
                            mutableIntStateOf(0)
                        }
                        val sourceDetail by produceState<TaskDetailUiState>(
                            initialValue = TaskDetailUiState.Loading,
                            route.sourceType,
                            route.sourceTaskId,
                            route.runId,
                            detailRevision.intValue,
                            navigationResetKey,
                        ) {
                            if (route.sourceType == TaskInboxSource.SCHEDULED.sourceType && !route.readOnly) {
                                value = TaskDetailUiState.Missing
                            } else {
                                value = loadTaskDetail(
                                    context = context,
                                    sourceType = route.sourceType,
                                    sourceTaskId = route.sourceTaskId,
                                    runId = route.runId,
                                    conversationTitles = agentState.conversationTitlesSnapshot(),
                                )
                            }
                        }
                        TaskDetailScreen(
                            sourceType = route.sourceType,
                            taskId = route.sourceTaskId,
                            runId = route.runId,
                            readOnly = route.readOnly,
                            detailState = sourceDetail,
                            onRetryDetail = { detailRevision.intValue++ },
                            onOpenDetailDecision = { decisionId, taskId, runId, conversationId ->
                                decisionQueue = listOf(DecisionQueueItem(
                                    decisionId = decisionId,
                                    taskId = taskId,
                                    runId = runId,
                                    conversationId = conversationId,
                                ))
                                activeDecision = decisionQueue.single()
                            },
                            onOpenConversation = { source, conversationKey, runId ->
                                uiScope.launch {
                                    val opened = when (source) {
                                        AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE -> {
                                            agentState.refreshRuntimeResultsAwait()
                                            agentState.openConversationForResult(conversationKey)
                                        }
                                        null -> false
                                        else -> {
                                            val opened = agentState.openArchivedConversation(source, conversationKey)
                                            if (opened) {
                                                conversationPaneOpen = false
                                                navigator.popToChat()
                                                navigationResetKey++
                                            }
                                            opened
                                        }
                                    }
                                    if (opened) {
                                        AgentRuntimeResultStore.remove(context, runId)
                                    } else {
                                        LumenToast.show(context, R.string.ui_misc_scheduled_run_no_conversation, ToastKind.Info)
                                    }
                                }
                            },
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
                                        LumenToast.show(context, R.string.ui_misc_scheduled_run_no_conversation, ToastKind.Info)
                                    }
                                }
                            },
                            onOpenDecision = { run ->
                                val decisionId = run.pendingDecisionId ?: return@TaskDetailScreen
                                decisionQueue = listOf(
                                    DecisionQueueItem(decisionId = decisionId, taskId = run.taskId, runId = run.id),
                                )
                                activeDecision = decisionQueue.single()
                            },
                            onBack = ::popRoute,
                        )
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

    // 决策面板（改造方案 §2.2）：在当前页原地弹出，处理后留在原页；队列内自动切到下一条。
    activeDecision?.let { route ->
    key(route.decisionId) {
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
                            LaunchedEffect(route) { activeDecision = null }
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
                                    activeDecision = next
                                } else {
                                    activeDecision = null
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
                                        LumenToast.show(context, R.string.ui2_decision_write_failed, ToastKind.Error)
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
                                            LumenToast.show(context, R.string.ui2_decision_resume_unavailable, ToastKind.Error)
                                        }
                                    }
                                    PendingDecisionNotificationCenter.resolve(context, current.decisionId)
                                    advanceDecisionQueue()
                                }
                            }
                            DecisionSheet(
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
                                onDismiss = { activeDecision = null },
                            )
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
    val onboardingReplay by OnboardingPrefs.replayRequested.collectAsStateWithLifecycle()
    var showOnboarding by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!OnboardingPrefs.isCompleted(context)) {
            // 已配置过模型的老用户直接视为完成，不打扰。
            val hasProviders = withContext(Dispatchers.IO) {
                runCatching { ProviderRepository.providersFlow().first().isNotEmpty() }.getOrDefault(false)
            }
            if (hasProviders) OnboardingPrefs.markCompleted(context) else showOnboarding = true
        }
    }
    LaunchedEffect(onboardingReplay) { if (onboardingReplay) showOnboarding = true }
    if (showOnboarding) {
        val finishOnboarding = {
            OnboardingPrefs.markCompleted(context)
            showOnboarding = false
        }
        OnboardingOverlay(
            onConfigureModel = {
                finishOnboarding()
                pushRoute(AppRoute.ModelProviders)
            },
            onOpenPermissions = {
                finishOnboarding()
                pushRoute(AppRoute.SystemHealth)
            },
            onFinish = finishOnboarding,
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
)
