package io.github.luy.xiaoleai.ui.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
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
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.device.DeviceLocationProvider
import io.github.luy.xiaoleai.agent.device.RootAccess
import io.github.luy.xiaoleai.agent.root.RootModule
import io.github.luy.xiaoleai.agent.root.RootModuleStore
import io.github.luy.xiaoleai.ui.screens.scheduled.ScheduledTaskDetailScreen
import io.github.luy.xiaoleai.ui.screens.scheduled.ScheduledTaskEditorScreen
import io.github.luy.xiaoleai.ui.screens.scheduled.ScheduledTasksScreen
import io.github.luy.xiaoleai.ui.screens.growth.GrowthScreen
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import io.github.luy.xiaoleai.ui.screens.settings.PrivacyModelsScreen
import io.github.luy.xiaoleai.ui.screens.settings.DeviceScreen
import io.github.luy.xiaoleai.ui.screens.works.WorkDetailScreen
import io.github.luy.xiaoleai.ui.screens.works.WorkLibraryScreen
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import io.github.luy.xiaoleai.ui.screens.settings.AppearanceSettingsScreen
import io.github.luy.xiaoleai.ui.screens.settings.theme.ThemeStoreScreen
import io.github.luy.xiaoleai.ui.IncomingShareRequest
import io.github.luy.xiaoleai.ui.screens.settings.SettingsScreen
import io.github.luy.xiaoleai.ui.screens.settings.SettingsCategoryScreen
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginNavigate
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginAttach
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginActiveComposerSession
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginOverlaySlot
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginPageSlot
import io.github.luy.xiaoleai.ui.components.plugin.LocalPluginFeedbackSlot
import io.github.luy.xiaoleai.ui.components.plugin.PluginPanelPageHost
import io.github.luy.xiaoleai.ui.components.plugin.PluginEffectHostState
import io.github.luy.xiaoleai.ui.components.plugin.PluginMicroOverlay
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.plugin.pluginPageRoute
import io.github.luy.xiaoleai.ui.screens.plugins.PluginDetailScreen
import io.github.luy.xiaoleai.ui.screens.plugins.PluginConfigScreen
import io.github.luy.xiaoleai.ui.screens.plugins.PluginLogsScreen
import io.github.luy.xiaoleai.ui.screens.onboarding.MapleOnboarding
import io.github.luy.xiaoleai.ui.screens.onboarding.OnboardingScreen
import io.github.luy.xiaoleai.ui.screens.settings.AppUpdateDialog
import io.github.luy.xiaoleai.data.update.AppUpdateStore
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import io.github.luy.xiaoleai.ui.screens.settings.AboutScreen
import io.github.luy.xiaoleai.ui.screens.settings.BackgroundRunSettingsScreen
import io.github.luy.xiaoleai.ui.screens.phone.PhoneApprovalDialogHost
import io.github.luy.xiaoleai.ui.screens.phone.PhoneControlScreen
import io.github.luy.xiaoleai.ui.screens.phone.MapleDiveScreen
import io.github.luy.xiaoleai.ui.screens.phone.PhonePages
import io.github.luy.xiaoleai.ui.screens.settings.OpenSourceLicensesScreen
import io.github.luy.xiaoleai.ui.screens.settings.SystemEntrySettingsScreen
import io.github.luy.xiaoleai.ui.screens.terminal.InstallLogScreen
import io.github.luy.xiaoleai.ui.components.ChatImagePreviewHost
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.LocalChatImagePreviewer
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.rememberPageRenderSnapshot
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.model.AgentChatUiState
import io.github.luy.xiaoleai.ui.model.AgentModelPickerUiState
import io.github.luy.xiaoleai.ui.components.chat.LocalSlashHost
import io.github.luy.xiaoleai.ui.components.chat.SlashHost
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityItemManifest
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.data.repository.McpServerRepository
import io.github.luy.xiaoleai.ui.model.ConversationHistoryLoadState
import io.github.luy.xiaoleai.ui.model.ConversationPaneUiState
import io.github.luy.xiaoleai.ui.model.AgentHomeAction
import io.github.luy.xiaoleai.ui.model.AgentMemoryAction
import io.github.luy.xiaoleai.ui.model.AgentSkillsAction
import io.github.luy.xiaoleai.ui.model.AgentSystemEnhanceAction
import io.github.luy.xiaoleai.ui.model.AgentToolsAction
import io.github.luy.xiaoleai.ui.model.ConversationSummaryUi
import io.github.luy.xiaoleai.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import io.github.luy.xiaoleai.ui.model.PermissionHealthAction
import io.github.luy.xiaoleai.ui.model.roleplayChatUi
import io.github.luy.xiaoleai.ui.navigation.AgentNavigator
import io.github.luy.xiaoleai.ui.navigation.AppRoute
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import io.github.luy.xiaoleai.ui.screens.providers.CommunityCatalogProviderScreen
import io.github.luy.xiaoleai.ui.screens.providers.CommunityCatalogScreen
import io.github.luy.xiaoleai.ui.screens.providers.ModelProviderDetailScreen
import io.github.luy.xiaoleai.ui.screens.providers.ModelProviderListScreen
import io.github.luy.xiaoleai.ui.screens.backup.DataBackupScreen
import io.github.luy.xiaoleai.ui.screens.browser.AgentBrowserActivity
import io.github.luy.xiaoleai.agent.browser.BrowserSessionRegistry
import io.github.luy.xiaoleai.ui.screens.characters.CharacterDetailScreen
import io.github.luy.xiaoleai.ui.screens.characters.CharacterEditorScreen
import io.github.luy.xiaoleai.ui.screens.characters.CharacterLibraryScreen
import io.github.luy.xiaoleai.ui.screens.characters.CharacterMemoryScreen
import io.github.luy.xiaoleai.ui.screens.characters.CharacterPersonaScreen
import io.github.luy.xiaoleai.ui.screens.community.CommunityCenterScreen
import io.github.luy.xiaoleai.ui.screens.modules.RootModulesScreen
import io.github.luy.xiaoleai.ui.screens.plugins.PluginsScreen
import io.github.luy.xiaoleai.ui.screens.community.CommunityHubScreen
import io.github.luy.xiaoleai.ui.screens.community.localItemsFor
import io.github.luy.xiaoleai.ui.screens.enhance.SystemEnhanceScreen
import io.github.luy.xiaoleai.ui.screens.home.AgentHomeScreen
import io.github.luy.xiaoleai.ui.screens.mcp.McpServerDetailScreen
import io.github.luy.xiaoleai.ui.screens.mcp.McpServersScreen
import io.github.luy.xiaoleai.ui.screens.library.SkillLibraryScreen
import io.github.luy.xiaoleai.ui.screens.memory.AgentMemoryScreen
import io.github.luy.xiaoleai.ui.screens.permissions.BackgroundRunAccess
import io.github.luy.xiaoleai.ui.screens.prompts.PromptsScreen
import io.github.luy.xiaoleai.ui.screens.permissions.attentionCountOrNull
import io.github.luy.xiaoleai.ui.screens.permissions.PermissionHealthScreen
import io.github.luy.xiaoleai.ui.screens.settings.AssistantOverlaySettingsScreen
import io.github.luy.xiaoleai.ui.screens.settings.ConversationTitleSettingsScreen
import io.github.luy.xiaoleai.ui.screens.skills.AgentSkillsScreen
import io.github.luy.xiaoleai.ui.screens.subagent.SubagentSettingsScreen
import io.github.luy.xiaoleai.ui.screens.terminal.LinuxEnvironmentScreen
import io.github.luy.xiaoleai.ui.screens.terminal.LinuxFilesScreen
import io.github.luy.xiaoleai.ui.screens.terminal.CustomLinuxToolsScreen
import io.github.luy.xiaoleai.ui.screens.terminal.SharedFoldersScreen
import io.github.luy.xiaoleai.ui.screens.terminal.TerminalEntryScreen
import io.github.luy.xiaoleai.ui.screens.terminal.WorkspaceScreen
import io.github.luy.xiaoleai.ui.screens.imagegen.ImageGenGalleryScreen
import io.github.luy.xiaoleai.ui.screens.imagegen.ImageGenSettingsScreen
import io.github.luy.xiaoleai.ui.screens.tools.AgentToolsScreen
import io.github.luy.xiaoleai.ui.screens.tools.WebToolsSettingsScreen
import io.github.luy.xiaoleai.ui.screens.voice.SpeechOssScreen
import io.github.luy.xiaoleai.ui.screens.voice.SpeechRecognitionScreen
import io.github.luy.xiaoleai.ui.screens.voice.SpeechSettingsScreen
import io.github.luy.xiaoleai.ui.screens.voice.SpeechSynthesisScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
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
import io.github.luy.xiaoleai.ui.state.AgentAppState
import io.github.luy.xiaoleai.ui.state.ArchivedConversationRequest
import io.github.luy.xiaoleai.ui.state.CharacterLibraryViewModel
import io.github.luy.xiaoleai.ui.state.CommunityCatalogViewModel
import io.github.luy.xiaoleai.ui.state.ConversationMarkdownExporter
import io.github.luy.xiaoleai.ui.state.buildToolsState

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
    sharedContent: IncomingShareRequest? = null,
    onSharedContentAccepted: () -> Unit = {},
    openSpeechSettings: Boolean = false,
    openTerminal: Boolean = false,
    openMcpServerHost: Boolean = false,
    onMcpServerHostOpened: () -> Unit = {},
    onTerminalOpened: () -> Unit = {},
    onSpeechSettingsOpened: () -> Unit = {},
    onAssistantConversationOpened: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val backStack = rememberNavBackStack<AppRoute>(AppRoute.Home)
    LaunchedEffect(openMcpServerHost) {
        if (openMcpServerHost) {
            if (backStack.lastOrNull() != AppRoute.McpServerHost) backStack.add(AppRoute.McpServerHost)
            onMcpServerHostOpened()
        }
    }
    LaunchedEffect(openSpeechSettings) {
        if (openSpeechSettings) {
            if (backStack.lastOrNull() != AppRoute.SpeechSettings) backStack.add(AppRoute.SpeechSettings)
            onSpeechSettingsOpened()
        }
    }
    LaunchedEffect(openTerminal) {
        if (openTerminal) {
            if (backStack.lastOrNull() !is AppRoute.Terminal) backStack.add(AppRoute.Terminal())
            onTerminalOpened()
        }
    }
    val navigator = remember(backStack) { AgentNavigator(backStack) }
    var navigationResetKey by rememberSaveable { mutableIntStateOf(0) }
    val appViewModel = viewModel<AgentAppViewModel>()
    LaunchedEffect(appViewModel) { appViewModel.awaitInitialized() }
    val agentState = appViewModel.state
    if (agentState == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MapleLoadingState(text = stringResource(R.string.conversation_loading))
        }
        return
    }
    val skills = appViewModel.skills
    val memory = appViewModel.memory
    val permissionHealth = appViewModel.permissionHealth
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.locales) {
        io.github.luy.xiaoleai.agent.plugin.PluginStore.updateLocale(configuration.locales[0].toLanguageTag())
    }
    val toolsState = remember(configuration) { buildToolsState(context) }
    LaunchedEffect(agentState, configuration.locales.toLanguageTags()) {
        agentState.refreshConversationSummaries()
    }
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
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error(resources.getString(R.string.conversation_export_failed))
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
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    // 首次使用引导：第一次启动、本机还没有可用模型时自动打开一次；
    // 由外部请求（分享、打开会话等）启动时不占用这次机会。
    LaunchedEffect(Unit) {
        if (backStack.lastOrNull() == AppRoute.Home &&
            MapleOnboarding.shouldOfferAtLaunch(context) &&
            backStack.lastOrNull() == AppRoute.Home
        ) {
            navigator.push(AppRoute.Onboarding)
        }
    }

    val updateStore = remember(context) { AppUpdateStore.get(context) }
    LifecycleStartEffect(updateStore) {
        updateStore.checkAtLaunch()
        onStopOrDispose {}
    }
    val launchUpdate by updateStore.launchPrompt.collectAsStateWithLifecycle()

    LaunchedEffect(requestedConversationId) {
        val conversationId = requestedConversationId ?: return@LaunchedEffect
        agentState.selectConversation(conversationId)
        conversationPaneOpen = false
        navigator.popToHome()
        onRequestedConversationOpened()
    }

    LaunchedEffect(requestedArchivedConversation) {
        val request = requestedArchivedConversation ?: return@LaunchedEffect
        // 外部入口的结果要先导入归档才有会话；找不到时停在当前界面，不切到无关的会话。
        if (agentState.openArchivedConversation(request.source, request.conversationKey)) {
            conversationPaneOpen = false
            navigator.popToHome()
        }
        onArchivedConversationOpened()
    }

    LaunchedEffect(requestedScheduledTaskId) {
        val taskId = requestedScheduledTaskId ?: return@LaunchedEffect
        conversationPaneOpen = false
        navigator.push(AppRoute.ScheduledTaskDetail(taskId))
        onScheduledTaskOpened()
    }

    LaunchedEffect(assistantConversationKey) {
        val conversationKey = assistantConversationKey ?: return@LaunchedEffect
        val opened = agentState.openAssistantConversation(conversationKey)
        if (opened) {
            conversationPaneOpen = false
            // 接管落到主聊天舞台：与主界面同一页面、同一侧边对话列表，不再开独立对话页。
            navigator.popToHome()
        }
        onAssistantConversationOpened(opened)
    }

    LaunchedEffect(sharedContent) {
        val request = sharedContent ?: return@LaunchedEffect
        focusManager.clearFocus()
        conversationPaneOpen = false
        if (backStack.lastOrNull() != AppRoute.Home) {
            navigator.popToHome()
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

    fun openAccounts() {
        pushRoute(AppRoute.SettingsCategoryPage(SettingsCategory.Accounts))
    }

    fun popRoute() {
        if (!navigator.pop()) {
            (context as? Activity)?.finish()
        }
    }

    fun selectConversation(conversationId: String) {
        focusManager.clearFocus()
        agentState.selectConversation(conversationId)
        navigator.popToHome()
        conversationPaneOpen = false
    }

    fun createConversation() {
        focusManager.clearFocus()
        agentState.createConversation()
        navigator.popToHome()
        conversationPaneOpen = false
    }

    // 权限页与首次引导共用同一个处理：同一项权限在两处打开同一个系统页面、给同样的反馈。
    fun openPermissionItem(itemId: String) {
        when (itemId) {
            LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
            "calendar" -> locationPermissionLauncher.launch(io.github.luy.xiaoleai.agent.device.CalendarPermissions.requested)
            "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            "accessibility" -> {
                // 受限设置下系统开关是灰的，直接去应用信息页“允许受限设置”；其余情况去无障碍设置。
                val intent = if (BackgroundRunAccess.isRestrictedSettingsBlocked(context) &&
                    !BackgroundRunAccess.isAccessibilityServiceListed(context)
                ) {
                    BackgroundRunAccess.appDetailsSettingsIntent(context)
                } else {
                    BackgroundRunAccess.accessibilitySettingsIntent()
                }
                runCatching { context.startActivity(intent) }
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
                // 厂商耗电管理页与“后台运行”页同一个入口；Root 命令打不开时退回系统电池优化页。
                if (BackgroundRunAccess.isVendorPowerControlAvailable()) {
                    uiScope.launch {
                        val failure = withContext(Dispatchers.IO) {
                            runCatching { BackgroundRunAccess.openVendorPowerControl(context) }
                                .getOrElse { it.message.orEmpty() }
                        }
                        if (failure != null) {
                            runCatching { context.startActivity(BackgroundRunAccess.batteryOptimizationSettingsIntent()) }
                        }
                    }
                } else {
                    runCatching {
                        context.startActivity(BackgroundRunAccess.batteryOptimizationSettingsIntent())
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
                    context.startActivity(BackgroundRunAccess.notificationListenerSettingsIntent())
                }
            }
            "usage_access" -> {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }
            "notifications" -> {
                runCatching {
                    context.startActivity(BackgroundRunAccess.notificationSettingsIntent(context))
                }
            }
            "root" -> pushRoute(AppRoute.SystemEnhance)
        }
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
        home: HomeRouteSnapshot? = null,
        content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
    ) {
        AgentAppShell(
            currentRoute = route,
            isCurrentRoute = backStack.lastOrNull() == route,
            conversationPaneState = home?.pane,
            isConversationPaneOpen = conversationPaneOpen,
            onBack = { popRoute() },
            onOpenCommunityHub = { pushRoute(AppRoute.CommunityHub) },
            onOpenConversationPane = { conversationPaneOpen = true },
            onDismissConversationPane = { conversationPaneOpen = false },
            onSearchConversations = { query -> agentState.updateSearchQuery(query) },
            onNewConversation = { createConversation() },
            onOpenTerminal = { pushRoute(AppRoute.Terminal()) },
            onOpenBrowser = { openConversationBrowser() },
            onSelectConversation = { conversationId -> selectConversation(conversationId) },
            onConversationTogglePin = { conversation ->
                agentState.toggleConversationPin(conversation.id)
            },
            onConversationTogglePrivacy = { conversation -> agentState.toggleConversationPrivacy(conversation.id) },
            onConversationRename = { conversation ->
                conversationRenameTarget = conversation
            },
            onConversationBranch = { conversation ->
                agentState.branchConversation(conversation.id)
                conversationPaneOpen = false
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
            onOpenPlugins = { pushRoute(AppRoute.Plugins) },
            onOpenSkills = { pushRoute(AppRoute.Skills) },
            onOpenScheduledTasks = { pushRoute(AppRoute.ScheduledTasks) },
            onOpenWorks = { pushRoute(AppRoute.Works) },
            onOpenGrowth = { pushRoute(AppRoute.Growth) },
            onOpenCharacters = { pushRoute(AppRoute.Characters) },
            onOpenPermissions = { pushRoute(AppRoute.Permissions) },
            onOpenSettings = { pushRoute(AppRoute.Settings) },
            onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
            onOpenConversationGroups = { pushRoute(AppRoute.ConversationGroups) },
            homeTitle = home?.title,
            homeCharacter = home?.chat?.roleplayChatUi(),
            homeModelPickerState = home?.picker,
            isHomeStreaming = home?.chat?.isStreaming == true,
            hasPermissionAttention = home?.hasPermissionAttention == true,
            onHomeModelSelected = agentState::selectModel,
            onOpenModelProvider = { providerId -> pushRoute(AppRoute.ModelProviderDetail(providerId)) },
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
        // 屏幕浮窗无法显示时，确认卡与“需要你来操作”卡在应用内弹出。
        PhoneApprovalDialogHost()
        // 对话里点开 Linux 环境内的文件：交给文件检查器页面。
        LaunchedEffect(Unit) {
            io.github.luy.xiaoleai.ui.components.chat.ChatFileOpener.routeRequests.collect { pushRoute(it) }
        }
        // 回答正文里的文件链接：打开失败时直接提示原因。
        LaunchedEffect(Unit) {
            io.github.luy.xiaoleai.ui.components.chat.ChatFileOpener.fileLinkRequests.collect { file ->
                val failure = io.github.luy.xiaoleai.ui.components.chat.ChatFileOpener.open(context, file)
                if (failure != null) android.widget.Toast.makeText(context, failure, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        LaunchedEffect(previewer, navigationResetKey) {
            snapshotFlow { backStack.lastOrNull() to agentState.conversationPaneState.selectedConversationId }.collect {
                io.github.luy.xiaoleai.ui.components.ChatVideoPreviewRequests.dismiss()
                if (previewer?.request != null) {
                    previewer.closeImmediately()
                }
            }
        }
        // 输入框和气泡里的会话链接：点开后在这里弹出轻量预览，可直接打开该对话。
        var referencePreviewId by remember { mutableStateOf<String?>(null) }
        val referenceHaptics = io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics()
        val openReferencePreview = remember(referenceHaptics) {
            { conversationId: String ->
                referenceHaptics.click()
                focusManager.clearFocus()
                referencePreviewId = conversationId
            }
        }
        key(navigationResetKey) {
            val overlaySlot = remember { mutableStateOf<PluginEffectHostState?>(null) }
            val pageSlot = remember { mutableStateOf<PluginEffectHostState?>(null) }
            val feedbackSlot = remember { mutableStateOf<PluginEffectHostState?>(null) }
            DisposableEffect(backStack.lastOrNull()) {
                onDispose { pageSlot.value?.dismissPanel() }
            }
            val activeSwipeDismiss = LocalAppearanceSettings.current.swipeDismissEnabled
                .let { enabled -> swipeBackDirection.takeIf { enabled } }
            CompositionLocalProvider(
                LocalNavAccessibleRoute provides backStack.lastOrNull(),
                LocalPluginOverlaySlot provides overlaySlot,
                LocalPluginPageSlot provides pageSlot,
                LocalPluginFeedbackSlot provides feedbackSlot,
                LocalPluginAttach provides agentState::attachPluginAttachment,
                LocalPluginActiveComposerSession provides {
                    agentState.conversationPaneState.selectedConversationId?.takeIf {
                        backStack.lastOrNull() == AppRoute.Home && agentState.homeState.isConversationLoaded &&
                            agentState.homeState.messageEdit == null && !agentState.homeState.privacyMode
                    }
                },
                LocalPluginNavigate provides navigate@{ page, params ->
                    val pane = agentState.conversationPaneState
                    val id = params.optString("sessionId")
                    if (page == "session") {
                        if (params.has("messageId") || pane.conversations.none { it.id == id && !it.isPrivate }) return@navigate false
                        selectConversation(id)
                    } else {
                        if (id.isNotEmpty() && id != pane.selectedConversationId) return@navigate false
                        val destination = pluginPageRoute(page, params) ?: return@navigate false
                        if (destination != backStack.lastOrNull()) pushRoute(destination)
                    }
                    true
                },
                io.github.luy.xiaoleai.ui.components.chat.LocalConversationReferenceTitles provides agentState.conversationReferenceTitles,
                io.github.luy.xiaoleai.ui.components.chat.LocalConversationReferenceOpener provides openReferencePreview,
            ) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { popRoute() },
                    effects = NavDisplayEffects(
                        cornerClipRadius = rememberNavSystemCornerRadius(),
                        // 转场没播完也允许操作新页面；退出中的页面由 glassEntry 的输入遮挡单独拦住。
                        blockInputDuringTransition = false,
                    ),
                ) {
                    glassEntry<AppRoute.Home>(swipeDismiss = activeSwipeDismiss) {
                        val home = rememberPageRenderSnapshot {
                            HomeRouteSnapshot(
                                chat = agentState.homeState,
                                picker = agentState.modelPickerState,
                                pane = agentState.conversationPaneState,
                                title = agentState.currentConversationTitle,
                                branching = agentState.isBranchingCurrentConversation,
                                loading = agentState.isLoadingConversation,
                                loadFailed = agentState.conversationLoadFailed,
                                history = agentState.historyLoadState,
                                hasPermissionAttention =
                                    (permissionHealth.permissionHealthState.attentionCountOrNull() ?: 0) > 0,
                            )
                        }
                        val imageModel = home.picker.selectedModel?.isImageGeneration == true
                        val changingModel = home.picker.isChanging
                        val branching = home.branching
                        val modelRequest = remember { mutableStateOf(false) }
                        val slashHost = remember(toolsState, conversationPaneOpen, imageModel, changingModel, branching, navigator) {
                            SlashHost(
                                tools = toolsState,
                                drawerOpen = conversationPaneOpen,
                                imageModel = imageModel,
                                changingModel = changingModel,
                                branching = branching,
                                requestModel = modelRequest,
                                newConversation = ::createConversation,
                                branch = { id, draft -> agentState.branchConversation(id, draftText = draft) },
                                openVirtualDisplaySettings = { pushRoute(AppRoute.PhoneControl(PhonePages.VIRTUAL_DISPLAY)) },
                            )
                        }
                        CompositionLocalProvider(
                            LocalSlashHost provides slashHost,
                            io.github.luy.xiaoleai.ui.components.chat.LocalMapleDiveSettingsOpen provides {
                                pushRoute(AppRoute.MapleDive)
                            },
                        ) {
                        RoutedShell(route = AppRoute.Home, applyShellPadding = false, home = home) { shellPadding ->
                            AgentHomeScreen(
                                state = home.chat,
                                modelPickerState = home.picker,
                                isBranching = home.branching,
                                conversationKey = home.pane.selectedConversationId,
                                topInset = shellPadding.calculateTopPadding(),
                                onAction = { action ->
                                    when (action) {
                                        is AgentHomeAction.ReasoningEffortChanged ->
                                            agentState.updateReasoningEffort(action.effort)
                                        is AgentHomeAction.UltraModeChanged ->
                                            agentState.updateUltraMode(action.enabled)
                                        is AgentHomeAction.GoalModeArmedChanged ->
                                            agentState.updateGoalModeArmed(action.armed)
                                        is AgentHomeAction.DraftGoalMaxContinuationsChanged ->
                                            agentState.updateDraftGoalMaxContinuations(action.limit)
                                        is AgentHomeAction.MoveSubagentToBackground ->
                                            agentState.moveSubagentToBackground(action.messageId)
                                        is AgentHomeAction.QuestionOptionToggled ->
                                            agentState.toggleQuestionOption(action.messageId, action.questionId, action.optionId)
                                        is AgentHomeAction.QuestionCustomAnswerFocused ->
                                            agentState.focusQuestionCustomAnswer(action.messageId, action.questionId)
                                        is AgentHomeAction.QuestionCustomTextChanged ->
                                            agentState.updateQuestionCustomText(action.messageId, action.questionId, action.text)
                                        is AgentHomeAction.QuestionPageChanged ->
                                            agentState.navigateQuestion(action.messageId, action.questionId)
                                        is AgentHomeAction.SubmitQuestionAnswer ->
                                            agentState.submitQuestionAnswer(action.messageId, action.questionId, action.customText)
                                        AgentHomeAction.CompactContext -> agentState.compactCurrentContext()
                                        AgentHomeAction.LoadEarlierMessages -> agentState.loadEarlierMessages()
                                        is AgentHomeAction.HistoryViewportChanged -> agentState.updateHistoryViewport(action.atLatest)
                                        AgentHomeAction.RetryConversationLoad -> agentState.retryConversationLoad()
                                        is AgentHomeAction.ModelSelected -> agentState.selectModel(action.modelId)
                                        is AgentHomeAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                        is AgentHomeAction.MapleDiveArmedChanged -> agentState.updateMapleDiveArmed(action.armed)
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
                                            val impact = agentState.messageRegenerateImpact(action.id)
                                            if (impact?.laterTurnCount == 0 && !impact.keepsReply) {
                                                agentState.regenerateMessage(action.id)
                                            } else if (impact != null) {
                                                messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount, impact.keepsReply)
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
                                        AgentHomeAction.OpenModelProviders -> pushRoute(AppRoute.ModelProviders)
                                        is AgentHomeAction.OpenModelProvider ->
                                            pushRoute(AppRoute.ModelProviderDetail(action.providerId))
                                        is AgentHomeAction.OpenRecentConversation -> selectConversation(action.conversationId)
                                        is AgentHomeAction.OpenWork -> pushRoute(AppRoute.WorkDetail(action.workId, action.versionId))
                                        AgentHomeAction.OpenGrowth -> pushRoute(AppRoute.Growth)
                                    }
                                },
                                isLoadingConversation = home.loading,
                                conversationLoadFailed = home.loadFailed,
                                historyLoadState = home.history,
                                isDrawerOpen = conversationPaneOpen,
                                onBrowserCompanionVisibilityChanged = { visible ->
                                    if (visible) conversationPaneOpen = false
                                },
                                onOpenPhoneSkills = { pushRoute(AppRoute.PhoneControl(PhonePages.SKILLS)) },
                                recentConversations = home.pane.conversations,
                            )
                        }
                        }
                    }
                    glassEntry<AppRoute.Browser> { route ->
                        // 保留已保存路由的恢复入口；新打开操作直接进入原生浏览器窗口。
                        LaunchedEffect(route) {
                            context.startActivity(AgentBrowserActivity.createIntent(context, route.sessionKey))
                            backStack.remove(route)
                            if (backStack.isEmpty()) backStack.add(AppRoute.Home)
                        }
                    }
                    glassEntry<AppRoute.Terminal>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(Unit) { requestExecutionNotifications() }
                        RoutedShell(route = route) {
                            TerminalEntryScreen(
                                terminalStore = appViewModel.terminalStore,
                                consoleStore = appViewModel.consoleStore,
                                onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                                initialCwd = route.cwd,
                                initialInput = route.initialInput,
                            )
                        }
                    }
                    glassEntry<AppRoute.Tools>(swipeDismiss = activeSwipeDismiss) {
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
                    glassEntry<AppRoute.WebToolsSettings>(swipeDismiss = activeSwipeDismiss) {
                        WebToolsSettingsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.ImageGenSettings>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenSettingsScreen(
                            onBack = ::popRoute,
                            onOpenGallery = { pushRoute(AppRoute.ImageGenGallery) },
                        )
                    }
                    glassEntry<AppRoute.ImageGenGallery>(swipeDismiss = activeSwipeDismiss) {
                        ImageGenGalleryScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.Subagents>(swipeDismiss = activeSwipeDismiss) {
                        SubagentSettingsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.ConversationTitleSettings>(swipeDismiss = activeSwipeDismiss) {
                        ConversationTitleSettingsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.AssistantOverlaySettings>(swipeDismiss = activeSwipeDismiss) {
                        AssistantOverlaySettingsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.Modules>(swipeDismiss = activeSwipeDismiss) {
                        val rootState by RootAccess.state.collectAsStateWithLifecycle()
                        LaunchedEffect(Unit) { RootModuleStore.refresh(context) }
                        RootModulesScreen(
                            root = rootState,
                            onOpenCommunity = { pushRoute(AppRoute.ModuleCommunity) },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.Plugins>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { skills.refreshSkills() }
                        PluginsScreen(
                            onNavigate = { route -> pushRoute(route) },
                            state = skills.pluginsState,
                            groups = skills.pluginGroups.groups,
                            groupBusy = skills.pluginGroups.busy,
                            groupNotice = skills.pluginGroupNotice,
                            onCreateGroup = skills::createPluginGroup,
                            onMoveGroup = skills::movePluginGroup,
                            onMovePluginToGroup = skills::movePluginToGroup,
                            onImportPlugin = skills::importPluginZip,
                            onExportPlugin = skills::exportPlugin,
                            onAction = { action ->
                                when (action) {
                                    AgentSkillsAction.NavigateBack -> popRoute()
                                    AgentSkillsAction.OpenLibrary -> pushRoute(AppRoute.PluginCommunity)
                                    is AgentSkillsAction.ToggleSkill -> skills.toggleSkill(action.skillId, action.enabled)
                                    is AgentSkillsAction.DeleteSkill -> skills.deleteSkill(action.skillId)
                                    AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
                                    AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
                                    AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
                                    else -> Unit
                                }
                            },
                            onOpenLibrary = { pushRoute(AppRoute.PluginCommunity) },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.Skills>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            skills.refreshSkills()
                        }
                        AgentSkillsScreen(
                            state = skills.skillsState,
                            onAction = { action ->
                                when (action) {
                                    AgentSkillsAction.NavigateBack -> popRoute()
                                    is AgentSkillsAction.ImportZip -> skills.importSkillZip(action.uri)
                                    AgentSkillsAction.OpenLibrary -> pushRoute(AppRoute.SkillLibrary)
                                    AgentSkillsAction.OpenCommunityHub -> pushRoute(AppRoute.CommunityHub)
                                    AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
                                    AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
                                    AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
                                    is AgentSkillsAction.ToggleSkill -> skills.toggleSkill(action.skillId, action.enabled)
                                    is AgentSkillsAction.DeleteSkill -> skills.deleteSkill(action.skillId)
                                    is AgentSkillsAction.ReinstallBuiltin -> skills.reinstallBuiltin(action.skillId)
                                    is AgentSkillsAction.SelectImportGroup -> skills.selectImportGroup(action.groupId)
                                    is AgentSkillsAction.CreateGroup -> skills.createGroup(action.name)
                                    is AgentSkillsAction.MoveSkill -> skills.moveSkill(action.skillId, action.groupId)
                                    is AgentSkillsAction.MoveGroup -> skills.moveGroup(action.groupId, action.offset)
                                    is AgentSkillsAction.ToggleGroup -> skills.toggleGroup(action.groupId, action.enabled)
                                }
                            },
                        )
                    }
                    glassEntry<AppRoute.SkillLibrary>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            skills.refreshSkills()
                        }
                        // 安装走 Skills 页同一个 Store：同名替换确认、结果通知与安装分组都一致。
                        SkillLibraryScreen(
                            onOpenAccounts = ::openAccounts,
                            skillsState = skills.skillsState,
                            onInstallArchive = skills::installSkillArchive,
                            onOpenCommunity = {
                                pushRoute(AppRoute.CommunityHub)
                            },
                            onSkillsAction = { action ->
                                when (action) {
                                    AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
                                    AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
                                    AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
                                    else -> Unit
                                }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.Characters>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            characterStore.loadLibrary()
                        }
                        CharacterLibraryScreen(characterStore, { if (navigator.current() == AppRoute.Characters) pushRoute(it) }, ::popRoute)
                    }
                    glassEntry<AppRoute.PromptCommunity>(swipeDismiss = activeSwipeDismiss) {
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.SystemPrompt.wireValue,
                            onOpenAccounts = ::openAccounts,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.SkillCommunity>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { skills.refreshSkills() }
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.Skill.wireValue,
                            onOpenAccounts = ::openAccounts,
                            skills = skills.skillsState.skills,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.McpCommunity>(swipeDismiss = activeSwipeDismiss) {
                        val servers by remember { McpServerRepository.serversFlow() }.collectAsStateWithLifecycle(initialValue = emptyList())
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.Mcp.wireValue,
                            onOpenAccounts = ::openAccounts,
                            mcpServers = servers,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.CharacterCommunity>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { characterStore.loadLibrary() }
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.Character.wireValue,
                            onOpenAccounts = ::openAccounts,
                            characters = characterStore.characters,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.PluginCommunity>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) { skills.refreshSkills() }
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.Plugin.wireValue,
                            onOpenAccounts = ::openAccounts,
                            skills = skills.pluginsState.skills,
                            onInstallPluginArchive = { archive ->
                                skills.installPluginArchive(archive)
                                navigator.replace(AppRoute.Plugins)
                            },
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.ModuleCommunity>(swipeDismiss = activeSwipeDismiss) {
                        val moduleState by RootModuleStore.state.collectAsStateWithLifecycle()
                        LaunchedEffect(Unit) { RootModuleStore.refresh(context) }
                        CommunityCenterScreen(
                            kindValue = CommunityItemKind.Module.wireValue,
                            onOpenAccounts = ::openAccounts,
                            rootModules = moduleState.modules,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onInstallModule = { zip ->
                                // 只有根目录带 module.prop 的 ZIP 才交给 Root 管理器。
                                if (RootModule.readPackage(zip) != null) {
                                    RootModuleStore.install(context, zip)
                                }
                            },
                            onOpenHub = { pushRoute(AppRoute.CommunityHub) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.CommunityHub>(swipeDismiss = activeSwipeDismiss) {
                        val hubMcpServers by remember { McpServerRepository.serversFlow() }
                            .collectAsStateWithLifecycle(initialValue = emptyList())
                        val hubModuleState by RootModuleStore.state.collectAsStateWithLifecycle()
                        val hubLibrary = rememberCommunityLibraryStore()
                        val hubLibraryState by hubLibrary.state.collectAsStateWithLifecycle()
                        LaunchedEffect(Unit) {
                            skills.refreshSkills()
                            characterStore.loadLibrary()
                            RootModuleStore.refresh(context)
                        }
                        val hubLocalItems = hubLocalItems(
                            savedPrompts = hubLibraryState.savedPrompts.valueOrNull.orEmpty(),
                            skills = skills.skillsState.skills,
                            plugins = skills.pluginsState.skills,
                            characters = characterStore.characters,
                            mcpServers = hubMcpServers,
                            rootModules = hubModuleState.modules,
                        )
                        CommunityHubScreen(
                            onOpenAccounts = ::openAccounts,
                            localCounts = mapOf(
                                CommunityItemKind.SystemPrompt to hubLibraryState.savedPrompts.valueOrNull.orEmpty().size,
                                CommunityItemKind.Skill to skills.skillsState.skills.count { it.installed },
                                CommunityItemKind.Plugin to skills.pluginsState.skills.count { it.installed },
                                CommunityItemKind.Character to characterStore.characters.size,
                                CommunityItemKind.Mcp to hubMcpServers.size,
                                CommunityItemKind.Module to hubModuleState.modules.size,
                            ),
                            localItems = hubLocalItems,
                            onInstallSkillArchive = { archive ->
                                skills.installSkillArchive(archive)
                                navigator.replace(AppRoute.Skills)
                            },
                            onImportCharacter = { file ->
                                characterStore.importCard(file) { characterId ->
                                    navigator.replace(AppRoute.CharacterDetail(characterId))
                                }
                            },
                            onAddMcpConfiguration = { server ->
                                withContext(Dispatchers.IO) { McpServerRepository.add(server, "") }
                                navigator.replace(AppRoute.McpServers)
                            },
                            onInstallModule = { zip ->
                                if (RootModule.readPackage(zip) != null) {
                                    RootModuleStore.install(context, zip)
                                }
                            },
                            onInstallPluginArchive = { archive ->
                                skills.installPluginArchive(archive)
                                navigator.replace(AppRoute.Plugins)
                            },
                            onOpenKind = { kind ->
                                pushRoute(
                                    when (kind) {
                                        CommunityItemKind.SystemPrompt -> AppRoute.PromptCommunity
                                        CommunityItemKind.Skill -> AppRoute.SkillCommunity
                                        CommunityItemKind.Mcp -> AppRoute.McpCommunity
                                        CommunityItemKind.Character -> AppRoute.CharacterCommunity
                                        CommunityItemKind.Plugin -> AppRoute.PluginCommunity
                                        CommunityItemKind.Module -> AppRoute.ModuleCommunity
                                    },
                                )
                            },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.CharacterDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadDetail(route.characterId)
                        }
                        CharacterDetailScreen(route.characterId, characterStore, { if (navigator.current() == route) pushRoute(it) }, ::popRoute) { binding, greeting ->
                            if (navigator.current() == route) {
                                agentState.startCharacterConversation(binding, greeting)
                                conversationPaneOpen = false
                                navigator.popToHome()
                                // 开始新故事直接呈现首页；重置导航呈现态，避免多层退栈扫过角色列表。
                                navigationResetKey++
                            }
                        }
                    }
                    glassEntry<AppRoute.CharacterEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadEditor(route.characterId)
                        }
                        CharacterEditorScreen(route.characterId, characterStore, ::popRoute) { id ->
                            if (navigator.current() == route) navigator.replace(AppRoute.CharacterDetail(id))
                        }
                    }
                    glassEntry<AppRoute.CharacterPersona>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            characterStore.loadPersona()
                        }
                        CharacterPersonaScreen(characterStore) {
                            if (navigator.current() == AppRoute.CharacterPersona) popRoute()
                        }
                    }
                    glassEntry<AppRoute.CharacterMemory>(swipeDismiss = activeSwipeDismiss) { route ->
                        LaunchedEffect(route.characterId) {
                            characterStore.loadMemory(route.characterId)
                        }
                        CharacterMemoryScreen(route.characterId, characterStore, ::popRoute)
                    }
                    glassEntry<AppRoute.Permissions>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            permissionHealth.refreshPermissionHealth()
                        }
                        PermissionHealthScreen(
                            state = permissionHealth.permissionHealthState,
                            onAction = { action ->
                                when (action) {
                                    PermissionHealthAction.NavigateBack -> popRoute()
                                    is PermissionHealthAction.OpenItemAction -> openPermissionItem(action.itemId)
                                }
                            },
                        )
                    }
                    glassEntry<AppRoute.SystemEnhance>(swipeDismiss = activeSwipeDismiss) {
                        SystemEnhanceScreen(
                            onAction = { action ->
                                when (action) {
                                    AgentSystemEnhanceAction.NavigateBack -> popRoute()
                                    AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                                    AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                                }
                            },
                            onNavigate = { route -> pushRoute(route) },
                        )
                    }
                    glassEntry<AppRoute.Workspace>(swipeDismiss = activeSwipeDismiss) { route ->
                        WorkspaceScreen(onBack = ::popRoute, onNavigate = { destination -> pushRoute(destination) }, openPath = route.openPath)
                    }
                    glassEntry<AppRoute.BlockedPaths>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.root.BlockedPathsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.Settings>(swipeDismiss = activeSwipeDismiss) {
                        SettingsScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    glassEntry<AppRoute.SettingsCategoryPage>(swipeDismiss = activeSwipeDismiss) { route ->
                        SettingsCategoryScreen(
                            category = route.category,
                            context = context,
                            onNavigate = { target -> pushRoute(target) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.PluginDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        PluginDetailScreen(name = route.name, onBack = ::popRoute, onNavigate = { target -> pushRoute(target) })
                    }
                    glassEntry<AppRoute.PluginConfig>(swipeDismiss = activeSwipeDismiss) { route ->
                        PluginConfigScreen(name = route.name, onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.PluginLogs>(swipeDismiss = activeSwipeDismiss) { route ->
                        PluginLogsScreen(name = route.name, onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.Onboarding>(swipeDismiss = activeSwipeDismiss) {
                        LaunchedEffect(Unit) {
                            permissionHealth.refreshPermissionHealth()
                        }
                        OnboardingScreen(
                            permissionState = permissionHealth.permissionHealthState,
                            onOpenPermission = ::openPermissionItem,
                            onNavigate = { route -> pushRoute(route) },
                            onFinish = { if (navigator.current() == AppRoute.Onboarding) popRoute() },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.SystemEntrySettings>(swipeDismiss = activeSwipeDismiss) {
                        SystemEntrySettingsScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.PhoneControl>(swipeDismiss = activeSwipeDismiss) { route ->
                        PhoneControlScreen(
                            page = route.page,
                            context = context,
                            permissionState = permissionHealth.permissionHealthState,
                            onOpenPermission = ::openPermissionItem,
                            onOpenPage = { page -> pushRoute(AppRoute.PhoneControl(page)) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.MapleDive>(swipeDismiss = activeSwipeDismiss) {
                        MapleDiveScreen(
                            context = context,
                            onBack = ::popRoute,
                            onOpenConnection = { pushRoute(AppRoute.PhoneControl(PhonePages.CONNECTION)) },
                        )
                    }
                    glassEntry<AppRoute.BackgroundRunSettings>(swipeDismiss = activeSwipeDismiss) {
                        BackgroundRunSettingsScreen(
                            context = context,
                            permissionState = permissionHealth.permissionHealthState,
                            onOpenPermission = ::openPermissionItem,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.About>(swipeDismiss = activeSwipeDismiss) {
                        AboutScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.OpenSourceLicenses>(swipeDismiss = activeSwipeDismiss) {
                        OpenSourceLicensesScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.InstallLog>(swipeDismiss = activeSwipeDismiss) { route ->
                        InstallLogScreen(
                            targetId = route.targetId,
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.SpeechSettings>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSettingsScreen(
                            onBack = ::popRoute,
                            onNavigate = { route -> pushRoute(route) },
                        )
                    }
                    glassEntry<AppRoute.SpeechRecognition>(swipeDismiss = activeSwipeDismiss) {
                        SpeechRecognitionScreen(
                            onBack = ::popRoute,
                            onOpenOss = { pushRoute(AppRoute.SpeechOss) },
                        )
                    }
                    glassEntry<AppRoute.SpeechSynthesis>(swipeDismiss = activeSwipeDismiss) {
                        SpeechSynthesisScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.SpeechOss>(swipeDismiss = activeSwipeDismiss) {
                        SpeechOssScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.AppearanceSettings>(swipeDismiss = activeSwipeDismiss) {
                        AppearanceSettingsScreen(
                            onBack = ::popRoute,
                            onOpenThemeStore = { pushRoute(AppRoute.ThemeStore) },
                        )
                    }
                    glassEntry<AppRoute.ThemeStore>(swipeDismiss = activeSwipeDismiss) {
                        ThemeStoreScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.DataBackup>(swipeDismiss = activeSwipeDismiss) {
                        DataBackupScreen(
                            context = context,
                            onBack = ::popRoute,
                            onExport = agentState::exportBackup,
                            onImport = agentState::importBackup,
                        )
                    }
                    glassEntry<AppRoute.Memory>(swipeDismiss = activeSwipeDismiss) {
                        val records by MemoryRecordRepository.state.collectAsStateWithLifecycle()
                        LaunchedEffect(Unit) {
                            memory.refreshMemory()
                        }
                        AgentMemoryScreen(
                            state = memory.memoryState,
                            records = records,
                            onAction = { action ->
                                when (action) {
                                    AgentMemoryAction.NavigateBack -> popRoute()
                                    AgentMemoryAction.Retry -> memory.refreshMemory()
                                    is AgentMemoryAction.ToggleEnabled -> memory.setMemoryEnabled(action.enabled)
                                    is AgentMemoryAction.ToggleAutoUpdate -> memory.setAutoUpdate(action.enabled)
                                    is AgentMemoryAction.DraftChanged -> memory.updateMemoryDraft(action.content)
                                    AgentMemoryAction.Save -> memory.saveMemory()
                                    AgentMemoryAction.Clear -> memory.clearMemory()
                                    AgentMemoryAction.DismissNotice -> memory.dismissMemoryNotice()
                                }
                            },
                        )
                    }
                    glassEntry<AppRoute.ConversationGroups>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.groups.ConversationGroupsScreen(
                            onBack = ::popRoute,
                            onOpenGroup = { groupId -> pushRoute(AppRoute.ConversationGroupMemory(groupId)) },
                        )
                    }
                    glassEntry<AppRoute.ConversationGroupMemory>(swipeDismiss = activeSwipeDismiss) { route ->
                        io.github.luy.xiaoleai.ui.screens.groups.ConversationGroupMemoryScreen(
                            groupId = route.groupId,
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.Prompts>(swipeDismiss = activeSwipeDismiss) {
                        PromptsScreen(
                            onOpenAccounts = ::openAccounts,
                            onOpenCommunity = {
                                pushRoute(AppRoute.CommunityHub)
                            },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.LinuxEnvironment>(swipeDismiss = activeSwipeDismiss) {
                        LinuxEnvironmentScreen(
                            context = context,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.SharedFolders>(swipeDismiss = activeSwipeDismiss) {
                        SharedFoldersScreen(
                            context = context,
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.LinuxFiles>(swipeDismiss = activeSwipeDismiss) { route ->
                        LinuxFilesScreen(
                            context = context,
                            distribution = route.distribution,
                            initialFilePath = route.openPath,
                            onBack = ::popRoute,
                            onNavigate = { next -> pushRoute(next) },
                        )
                    }
                    glassEntry<AppRoute.CustomLinuxTools>(swipeDismiss = activeSwipeDismiss) {
                        CustomLinuxToolsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.ConversationShare>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.share.ConversationShareScreen(
                            onBack = ::popRoute,
                            onImport = { document ->
                                agentState.importSharedConversation(document)
                                focusManager.clearFocus()
                                navigator.popToHome()
                                conversationPaneOpen = false
                            },
                        )
                    }
                    glassEntry<AppRoute.LocalChatServer>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.localserver.LocalServerScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.LoreBooks>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.lore.LoreBooksScreen(
                            onBack = ::popRoute,
                            onOpenBook = { bookId -> pushRoute(AppRoute.LoreBookDetail(bookId)) },
                        )
                    }
                    glassEntry<AppRoute.LoreBookDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        io.github.luy.xiaoleai.ui.screens.lore.LoreBookDetailScreen(
                            bookId = route.bookId,
                            onBack = ::popRoute,
                            onEditEntry = { entryId -> pushRoute(AppRoute.LoreEntryEditor(route.bookId, entryId)) },
                        )
                    }
                    glassEntry<AppRoute.LoreEntryEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        io.github.luy.xiaoleai.ui.screens.lore.LoreEntryEditorScreen(
                            bookId = route.bookId,
                            entryId = route.entryId,
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.RegexRules>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.lore.RegexRulesScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.QuickMessages>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.lore.QuickMessagesScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.ModelProviders>(swipeDismiss = activeSwipeDismiss) {
                        ModelProviderListScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute
                        )
                    }
                    glassEntry<AppRoute.CommunityCatalog>(swipeDismiss = activeSwipeDismiss) {
                        CommunityCatalogScreen(
                            store = communityCatalogStore,
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.CommunityCatalogProvider>(swipeDismiss = activeSwipeDismiss) { route ->
                        CommunityCatalogProviderScreen(
                            catalogId = route.catalogId,
                            store = communityCatalogStore,
                            onImported = { providerId -> navigator.replace(AppRoute.ModelProviderDetail(providerId)) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.McpServers>(swipeDismiss = activeSwipeDismiss) {
                        McpServersScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.McpServerHost>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.mcp.McpServerHostScreen(onNavigate = { pushRoute(it) }, onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.McpServerCalls>(swipeDismiss = activeSwipeDismiss) {
                        io.github.luy.xiaoleai.ui.screens.mcp.McpServerCallsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.McpServerDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        McpServerDetailScreen(
                            serverId = route.serverId,
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.Devices>(swipeDismiss = activeSwipeDismiss) {
                        DeviceScreen(
                            onBack = ::popRoute,
                            onOpenCommunityHub = { pushRoute(AppRoute.CommunityHub) },
                            onOpenBackup = { pushRoute(AppRoute.DataBackup) },
                        )
                    }
                    glassEntry<AppRoute.PrivacyModels>(swipeDismiss = activeSwipeDismiss) {
                        PrivacyModelsScreen(onBack = ::popRoute)
                    }
                    glassEntry<AppRoute.Growth>(swipeDismiss = activeSwipeDismiss) {
                        GrowthScreen(
                            onBack = ::popRoute,
                            onOpenCommunityHub = { pushRoute(AppRoute.CommunityHub) },
                        )
                    }
                    glassEntry<AppRoute.Works>(swipeDismiss = activeSwipeDismiss) {
                        WorkLibraryScreen(
                            onBack = ::popRoute,
                            onOpenWork = { workId -> pushRoute(AppRoute.WorkDetail(workId)) },
                            onOpenCommunityHub = { pushRoute(AppRoute.CommunityHub) },
                        )
                    }
                    glassEntry<AppRoute.WorkDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        WorkDetailScreen(
                            workId = route.workId,
                            initialVersionId = route.initialVersionId,
                            onBack = ::popRoute,
                            onOpenConversation = { conversationId -> selectConversation(conversationId) },
                            onOpenConversationWithDraft = { conversationId, draftText ->
                                agentState.openConversationWithDraft(conversationId, draftText)
                                navigator.popToHome()
                                conversationPaneOpen = false
                            },
                        )
                    }
                    glassEntry<AppRoute.ScheduledTasks>(swipeDismiss = activeSwipeDismiss) {
                        ScheduledTasksScreen(
                            onNavigate = { route -> pushRoute(route) },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.ScheduledTaskDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        ScheduledTaskDetailScreen(
                            taskId = route.taskId,
                            onNavigate = { target -> pushRoute(target) },
                            onOpenRun = { run, task, isLive ->
                                val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
                                    ?: return@ScheduledTaskDetailScreen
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
                                        navigator.popToHome()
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
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.ScheduledTaskEditor>(swipeDismiss = activeSwipeDismiss) { route ->
                        ScheduledTaskEditorScreen(
                            taskId = route.taskId,
                            presetId = route.presetId,
                            onSaved = { savedId ->
                                if (route.taskId.isNullOrBlank()) {
                                    navigator.replace(AppRoute.ScheduledTaskDetail(savedId))
                                } else {
                                    popRoute()
                                }
                            },
                            onBack = ::popRoute,
                        )
                    }
                    glassEntry<AppRoute.ModelProviderDetail>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            providerId = route.providerId,
                            onBack = ::popRoute
                        )
                    }
                    glassEntry<AppRoute.ModelProviderNew>(swipeDismiss = activeSwipeDismiss) { route ->
                        ModelProviderDetailScreen(
                            newType = route.providerType,
                            onBack = ::popRoute
                        )
                    }
                }
                PluginPanelPageHost()
                if (backStack.lastOrNull() != AppRoute.Home) {
                    PluginMicroOverlay(
                        Modifier.statusBarsPadding().padding(top = MapleDimens.ButtonHeight).padding(MapleDimens.PageHorizontal),
                        allowed = referencePreviewId == null,
                    )
                }
                io.github.luy.xiaoleai.ui.components.chat.ConversationReferencePreviewSheet(
                    conversationId = referencePreviewId,
                    onDismiss = { referencePreviewId = null },
                    onOpen = { conversationId ->
                        referencePreviewId = null
                        selectConversation(conversationId)
                    },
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
        largeScreen = true,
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

    // 启动时发现的新版本：与关于页同一个更新状态与弹窗。
    AppUpdateDialog(
        show = launchUpdate != null,
        store = updateStore,
        onDismiss = updateStore::dismissLaunchPrompt,
    )

    // 主题背景音乐：只在主界面播放，界面重建时不中断。
    io.github.luy.xiaoleai.ui.theme.ThemeMusicHost(io.github.luy.xiaoleai.ui.theme.LocalThemeRuntime.current)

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
                        navigator.popToHome()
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
        if (target.keepsReply) {
            stringResource(R.string.maple_reply_regenerate_keep)
        } else if (target.laterTurnCount == 0) {
            stringResource(R.string.conversation_regenerate_current_turn)
        } else {
            pluralStringResource(
                R.plurals.conversation_regenerate_later_turns,
                target.laterTurnCount,
                target.laterTurnCount,
            )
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
            destructive = retainedRegenerate?.keepsReply != true,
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

private fun hubLocalItems(
    savedPrompts: List<io.github.luy.xiaoleai.data.library.SavedPrompt>,
    skills: List<io.github.luy.xiaoleai.ui.model.SkillItemUi>,
    plugins: List<io.github.luy.xiaoleai.ui.model.SkillItemUi>,
    characters: List<io.github.luy.xiaoleai.agent.roleplay.CharacterProfile>,
    mcpServers: List<io.github.luy.xiaoleai.data.model.McpServerSetting>,
    rootModules: List<io.github.luy.xiaoleai.agent.root.RootModuleEntry>,
): Map<io.github.luy.xiaoleai.data.library.CommunityItemKind, List<io.github.luy.xiaoleai.data.library.CommunityLocalItem>> {
    fun items(kind: io.github.luy.xiaoleai.data.library.CommunityItemKind, sourceSkills: List<io.github.luy.xiaoleai.ui.model.SkillItemUi>) =
        io.github.luy.xiaoleai.ui.screens.community.localItemsFor(
            kind = kind,
            savedPrompts = savedPrompts,
            skills = sourceSkills,
            characters = characters,
            mcpServers = mcpServers,
            rootModules = rootModules,
        )
    return io.github.luy.xiaoleai.data.library.CommunityItemKind.entries.associateWith { kind ->
        items(kind, if (kind == io.github.luy.xiaoleai.data.library.CommunityItemKind.Plugin) plugins else skills)
    }
}

private data class HomeRouteSnapshot(
    val chat: AgentChatUiState,
    val picker: AgentModelPickerUiState,
    val pane: ConversationPaneUiState,
    val title: String?,
    val branching: Boolean,
    val loading: Boolean,
    val loadFailed: Boolean,
    val history: ConversationHistoryLoadState,
    val hasPermissionAttention: Boolean,
)

private data class MessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
    val keepsReply: Boolean = false,
)
