package ai.xiaole.app.ui.app

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusProperties
import ai.xiaole.app.R
import ai.xiaole.app.data.model.TtsProvider
import ai.xiaole.app.data.repository.SpeechSettingsRepository
import ai.xiaole.app.ui.components.AdaptiveTopAppBar
import ai.xiaole.app.ui.components.AgentTopBarChatHeader
import ai.xiaole.app.ui.components.ChatImagePreviewHost
import ai.xiaole.app.ui.components.pane.AuxiliaryContent
import ai.xiaole.app.ui.components.pane.AuxiliaryPane
import ai.xiaole.app.ui.components.pane.ConversationPanePanel
import ai.xiaole.app.ui.components.pane.ConversationSidePaneScaffold
import ai.xiaole.app.ui.components.LocalChatImagePreviewer
import ai.xiaole.app.ui.components.RoleplayChatUi
import ai.xiaole.app.ui.components.TopBarBackButton
import ai.xiaole.app.ui.components.TopBarBackdrop
import ai.xiaole.app.ui.components.TopLayer
import ai.xiaole.app.ui.components.captureGlassBackdrop
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.progressiveTopBarBackdrop
import ai.xiaole.app.ui.components.rememberGlassBackdrop
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.layout.AdaptiveLayoutMetrics
import ai.xiaole.app.ui.layout.rememberIsWideScreen
import ai.xiaole.app.ui.layout.rememberWindowSizeClass
import ai.xiaole.app.ui.layout.WindowSizeClass
import ai.xiaole.app.ui.model.AgentModelPickerUiState
import ai.xiaole.app.ui.model.ConversationPaneUiState
import ai.xiaole.app.ui.model.ConversationSummaryUi
import ai.xiaole.app.ui.navigation.AppRoute
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Computer
import top.yukonga.miuix.kmp.icon.glass.GlobalVpn
import top.yukonga.miuix.kmp.icon.glass.More
import top.yukonga.miuix.kmp.icon.glass.NewMessage
import top.yukonga.miuix.kmp.icon.glass.SettingsFill
import ai.xiaole.app.ui.navigation.AppRoute.Capabilities
import top.yukonga.miuix.kmp.icon.glass.Sidebar
import top.yukonga.miuix.kmp.icon.glass.VolumeOff
import top.yukonga.miuix.kmp.icon.glass.VolumeUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ai.xiaole.app.ui.state.displayName

/**
 * Agent App 统一壳层。
 *
 * - 负责全局 Scaffold、状态栏/横向安全边距、顶层工具栏。
 * - 首页工具栏只保留历史入口与溢出菜单，保持聊天舞台干净。
 * - 非首页子路由统一提供返回按钮与标题，避免每个页面各自像独立设置页。
 * - Settings 由标准二级页骨架自己提供 TopAppBar，壳层在此路由不重复绘制。
 */
@Composable
internal fun AgentAppShell(
    currentRoute: AppRoute?,
    isCurrentRoute: Boolean,
    conversationPaneState: ConversationPaneUiState?,
    isConversationPaneOpen: Boolean,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onDismissConversationPane: () -> Unit,
    onSearchConversations: (String) -> Unit,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onConversationTogglePin: (ConversationSummaryUi) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onOpenCapabilities: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenTaskInbox: () -> Unit,
    taskAttentionCount: Int,
    onOpenCharacters: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenCompanion: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    modifier: Modifier = Modifier,
    homeTitle: String? = null,
    homeCharacter: RoleplayChatUi? = null,
    homeModelPickerState: AgentModelPickerUiState? = null,
    isHomeStreaming: Boolean = false,
    hasPermissionAttention: Boolean = false,
    onHomeModelSelected: (String) -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val windowSizeClass = rememberWindowSizeClass()
    val availableWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

    // 辅助栏内容状态（P7 §13 宽屏规范）
    // 默认显示工作过程面板（Process），用户可通过Tab切换
    var selectedContent by remember { mutableStateOf<AuxiliaryContent?>(AuxiliaryContent.Process()) }

    val pageContent: @Composable () -> Unit = {
        // 首页顶栏高度固定，不参与折叠；未绑定顶栏的滚动行为会吞掉聊天列表的单向滑动。
        val scrollBehavior = if (currentRoute is AppRoute.Chat) null else MiuixScrollBehavior()
        val pageBackdrop = rememberGlassBackdrop()
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
            ),
            topBar = {
                if (currentRoute !is AppRoute.Settings) {
                    AgentTopBar(
                        route = currentRoute,
                        isCurrentRoute = isCurrentRoute,
                        scrollBehavior = scrollBehavior,
                        backdrop = pageBackdrop,
                        onBack = onBack,
                        onOpenConversationPane = onOpenConversationPane,
                        onNewConversation = onNewConversation,
                        onOpenTerminal = onOpenTerminal,
                        onOpenBrowser = onOpenBrowser,
                        onOpenSettings = onOpenSettings,
                        homeTitle = homeTitle,
                        homeCharacter = homeCharacter,
                        homeModelPickerState = homeModelPickerState,
                        isHomeStreaming = isHomeStreaming,
                        onHomeModelSelected = onHomeModelSelected,
                        onOpenCharacter = onOpenCharacter,
                    )
                }
            },
        ) { padding ->
            CompositionLocalProvider(LocalGlassPageBackdrop provides pageBackdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .captureGlassBackdrop(pageBackdrop)
                        .then(
                            if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                            else Modifier,
                        ),
                ) {
                    content(padding)
                }
            }
        }
    }

    val shellContent: @Composable () -> Unit = {
        if (conversationPaneState != null && currentRoute is AppRoute.Chat) {
            // §13 宽屏响应式布局：Compact 使用抽屉，Medium/Expanded 使用常驻面板
            when (windowSizeClass) {
                WindowSizeClass.Compact -> {
                    // < 600dp：单栏，会话面板为抽屉（原有行为）
                    ConversationSidePaneScaffold(
                        state = conversationPaneState,
                        visible = isConversationPaneOpen,
                        backHandlerEnabled = isCurrentRoute,
                        onOpen = onOpenConversationPane,
                        onDismiss = onDismissConversationPane,
                        onSearchChange = onSearchConversations,
                        onNewConversation = onNewConversation,
                        onConversationSelected = onSelectConversation,
                         onConversationTogglePin = onConversationTogglePin,
                         onConversationRename = onConversationRename,
                         onConversationExport = onConversationExport,
                         onConversationDelete = onConversationDelete,
                        onOpenSettings = onOpenSettings,
                        onOpenModelProviders = onOpenModelProviders,
                        onOpenCapabilities = onOpenCapabilities,
                        onOpenSkills = onOpenSkills,
                        onOpenTaskInbox = onOpenTaskInbox,
                        taskAttentionCount = taskAttentionCount,
                        onOpenCharacters = onOpenCharacters,
                        onOpenCompanion = onOpenCompanion,
                        onOpenPermissions = onOpenPermissions,
                        activeModelLabel = homeModelPickerState?.selectedModel?.displayName,
                        hasPermissionAttention = hasPermissionAttention,
                    ) {
                        pageContent()
                    }
                }
                WindowSizeClass.Medium -> {
                    // Keep chat usable; a narrow rail can open full navigation as a modal panel.
                    val panelListState = rememberLazyListState()
                    var paneCollapsed by rememberSaveable { mutableStateOf(false) }
                    var showFullNavigation by rememberSaveable { mutableStateOf(false) }
                    val canExpandPane = availableWidth >= AdaptiveLayoutMetrics.ConversationPaneWidth + AdaptiveLayoutMetrics.ChatContentMinWidth
                    val compactPane = paneCollapsed || !canExpandPane
                    val paneWidth by animateDpAsState(
                        targetValue = if (compactPane) {
                            AdaptiveLayoutMetrics.ConversationPaneCollapsedWidth
                        } else {
                            AdaptiveLayoutMetrics.ConversationPaneWidth
                        },
                        animationSpec = spring(dampingRatio = 1f, stiffness = 146f),
                        label = "conversationPaneWidth",
                    )
                    val navigationPanel: @Composable (Dp, Boolean, () -> Unit, () -> Unit) -> Unit = { width, compact, expand, collapse ->
                        ConversationPanePanel(
                                 state = conversationPaneState,
                                 width = width,
                                 listState = panelListState,
                                 isRevealed = true,
                                 compact = compact,
                                 onExpand = expand,
                                 onCollapse = collapse,
                            activeModelLabel = homeModelPickerState?.selectedModel?.displayName,
                            hasPermissionAttention = hasPermissionAttention,
                            onSearchChange = onSearchConversations,
                             onNewConversation = { showFullNavigation = false; onNewConversation() },
                              onConversationSelected = { showFullNavigation = false; onSelectConversation(it) },
                             onConversationTogglePin = onConversationTogglePin,
                             onConversationRename = { showFullNavigation = false; onConversationRename(it) },
                             onConversationExport = { showFullNavigation = false; onConversationExport(it) },
                             onConversationDelete = { showFullNavigation = false; onConversationDelete(it) },
                             onOpenSettings = { showFullNavigation = false; onOpenSettings() },
                             onOpenModelProviders = { showFullNavigation = false; onOpenModelProviders() },
                             onOpenCapabilities = { showFullNavigation = false; onOpenCapabilities() },
                             onOpenSkills = { showFullNavigation = false; onOpenSkills() },
                             onOpenTaskInbox = { showFullNavigation = false; onOpenTaskInbox() },
                            taskAttentionCount = taskAttentionCount,
                             onOpenCharacters = { showFullNavigation = false; onOpenCharacters() },
                             onOpenPermissions = { showFullNavigation = false; onOpenPermissions() },
                             onOpenCompanion = { showFullNavigation = false; onOpenCompanion() },
                         )
                    }
                    Row(modifier = Modifier.fillMaxSize().focusProperties {
                        onEnter = { if (showFullNavigation) cancelFocusChange() }
                    }.focusGroup().then(
                        if (showFullNavigation) Modifier.clearAndSetSemantics {} else Modifier,
                    )) {
                        navigationPanel(paneWidth, compactPane,
                            { if (canExpandPane) paneCollapsed = false else showFullNavigation = true },
                            { paneCollapsed = true })
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = AdaptiveLayoutMetrics.ChatContentMaxWidth)
                                    .fillMaxHeight(),
                            ) {
                                pageContent()
                            }
                        }
                    }
                    if (showFullNavigation) {
                        val focusManager = LocalFocusManager.current
                        val keyboard = LocalSoftwareKeyboardController.current
                        LaunchedEffect(Unit) { focusManager.clearFocus(); keyboard?.hide() }
                        BackHandler(enabled = isCurrentRoute) { showFullNavigation = false }
                        // Keep navigation, its menus and root confirmations in one window.
                        TopLayer {
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                                    .clickable(interactionSource = null, indication = null,
                                        onClickLabel = stringResource(R.string.action_close)) { showFullNavigation = false })
                                navigationPanel(AdaptiveLayoutMetrics.ConversationPaneWidth, false,
                                    {}, { showFullNavigation = false })
                            }
                        }
                    }
                }
                WindowSizeClass.Expanded -> {
                    // At least 1040dp: navigation + usable chat + auxiliary pane.
                    val panelListState = rememberLazyListState()
                    Row(modifier = Modifier.fillMaxSize()) {
                        ConversationPanePanel(
                            state = conversationPaneState,
                            width = AdaptiveLayoutMetrics.ConversationPaneWidth,
                            listState = panelListState,
                            isRevealed = true, // 常驻模式，面板始终显示
                            activeModelLabel = homeModelPickerState?.selectedModel?.displayName,
                            hasPermissionAttention = hasPermissionAttention,
                            onSearchChange = onSearchConversations,
                            onNewConversation = onNewConversation,
                            onConversationSelected = onSelectConversation,
                            onConversationTogglePin = onConversationTogglePin,
                            onConversationRename = onConversationRename,
                            onConversationExport = onConversationExport,
                            onConversationDelete = onConversationDelete,
                            onOpenSettings = onOpenSettings,
                            onOpenModelProviders = onOpenModelProviders,
                            onOpenCapabilities = onOpenCapabilities,
                            onOpenSkills = onOpenSkills,
                            onOpenTaskInbox = onOpenTaskInbox,
                            taskAttentionCount = taskAttentionCount,
                            onOpenCharacters = onOpenCharacters,
                            onOpenPermissions = onOpenPermissions,
                            onOpenCompanion = onOpenCompanion,
                        )
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = AdaptiveLayoutMetrics.ChatContentMaxWidth)
                                    .fillMaxHeight(),
                            ) {
                                pageContent()
                            }
                        }
                        AuxiliaryPane(
                            width = AdaptiveLayoutMetrics.AuxiliaryPaneWidth,
                            content = selectedContent,
                        )
                    }
                }
            }
        } else {
            pageContent()
        }
    }

    if (LocalChatImagePreviewer.current != null) {
        Box(modifier = modifier.fillMaxSize()) {
            shellContent()
        }
    } else {
        ChatImagePreviewHost(modifier = modifier) {
            shellContent()
        }
    }
}

@Composable
private fun AgentTopBar(
    route: AppRoute?,
    isCurrentRoute: Boolean,
    scrollBehavior: ScrollBehavior?,
    backdrop: Backdrop?,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    homeTitle: String?,
    homeCharacter: RoleplayChatUi?,
    homeModelPickerState: AgentModelPickerUiState?,
    isHomeStreaming: Boolean,
    onHomeModelSelected: (String) -> Unit,
    onOpenCharacter: () -> Unit,
) {
    val isHome = route is AppRoute.Chat
    if (isHome && homeModelPickerState != null) {
        HomeTopBar(
            backdrop = backdrop,
            isCurrentRoute = isCurrentRoute,
            onOpenConversationPane = onOpenConversationPane,
            onNewConversation = onNewConversation,
            onOpenTerminal = onOpenTerminal,
            onOpenBrowser = onOpenBrowser,
            onOpenSettings = onOpenSettings,
        ) {
            AgentTopBarChatHeader(
                conversationTitle = homeTitle,
                character = homeCharacter,
                state = homeModelPickerState,
                isStreaming = isHomeStreaming,
                onModelSelected = onHomeModelSelected,
                onOpenCharacter = onOpenCharacter,
            )
        }
        return
    }

    AdaptiveTopAppBar(
        title = titleForRoute(route),
        backdrop = backdrop,
        expandable = route !is AppRoute.Terminal && !rememberIsWideScreen(),
        scrollBehavior = scrollBehavior,
        navigationIcon = { TopBarBackButton(onClick = onBack) },
        actions = {},
    )
}

@Composable
private fun HomeTopBar(
    backdrop: Backdrop?,
    isCurrentRoute: Boolean,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    centerContent: @Composable () -> Unit,
) {
    val surfaceColor = Lumen.colors.canvas
    val progressiveSource = progressiveTopBarBackdrop(backdrop)
    val bandBrush = remember(surfaceColor) { GlassTopAppBarDefaults.bandBrush(surfaceColor) }
    var backgroundCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val progressiveBackdrop = if (progressiveSource != null) {
        rememberLayerBackdrop {
            val coordinates = backgroundCoordinates?.takeIf { it.isAttached }
            with(progressiveSource) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
            drawContent()
        }
    } else {
        null
    }
    val buttonBackdrop = progressiveBackdrop ?: backdrop
    val captureModifier = if (progressiveBackdrop != null) {
        Modifier
            .onGloballyPositioned { backgroundCoordinates = it }
            .layerBackdrop(progressiveBackdrop)
    } else {
        Modifier
    }

    TopBarBackdrop(
        progressiveBackdrop = progressiveSource,
        backgroundColor = surfaceColor,
        fallbackBrush = bandBrush,
        captureModifier = captureModifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .height(60.dp)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                onClick = onOpenConversationPane,
                backdrop = buttonBackdrop,
            ) {
                Icon(
                    imageVector = MiuixIcons.Glass.Sidebar,
                    modifier = Modifier.size(28.dp),
                    tint = Lumen.colors.label1,
                    contentDescription = stringResource(R.string.action_conversation_history),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                centerContent()
            }
            TopBarOverflowMenu(
                backdrop = buttonBackdrop,
                isCurrentRoute = isCurrentRoute,
                onNewConversation = onNewConversation,
                onOpenTerminal = onOpenTerminal,
                onOpenBrowser = onOpenBrowser,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

@Composable
private fun TopBarOverflowMenu(
    backdrop: Backdrop?,
    isCurrentRoute: Boolean,
    onNewConversation: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    LaunchedEffect(isCurrentRoute) {
        if (!isCurrentRoute) showMenu = false
    }
    val moreAnchor = rememberGlassPopupAnchor()
    val scope = rememberCoroutineScope()
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsStateWithLifecycle(initialValue = null)
    val hasSpeechPlayback = speechSettings?.let { it.tts != TtsProvider.NONE } == true
    val autoReadEnabled = speechSettings?.chatAutoSpeak == true
    val newConversationText = stringResource(R.string.action_new_conversation)
    val openTerminalText = stringResource(R.string.action_open_terminal)
    val openBrowserText = stringResource(R.string.action_open_browser)
    val autoReadText = stringResource(
        if (autoReadEnabled) R.string.speech_disable_auto_read else R.string.speech_enable_auto_read,
    )
    val overlayBackdrop = currentGlassOverlayBackdrop() ?: backdrop

    GlassIconButton(
        onClick = { showMenu = true },
        backdrop = backdrop,
        modifier = Modifier.glassPopupAnchor(
            anchor = moreAnchor,
            cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
            floating = true,
        ),
    ) {
        Icon(
            imageVector = MiuixIcons.Glass.More,
            modifier = Modifier
                .size(28.dp)
                .glassPopupAnchorContent(moreAnchor),
            tint = Lumen.colors.label1,
            contentDescription = stringResource(R.string.action_more),
        )
    }

    if (isCurrentRoute) {
        TopLayer {
            GlassTransformPopup(
                show = showMenu,
                onDismissRequest = { showMenu = false },
                anchor = moreAnchor,
                backdrop = overlayBackdrop,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Glass.More,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = Lumen.colors.label1,
                    )
                },
            ) {
                GlassPopupItem(
                    text = newConversationText,
                    icon = MiuixIcons.Glass.NewMessage,
                    onClick = {
                        showMenu = false
                        onNewConversation()
                    },
                )
                GlassPopupItem(
                    text = openTerminalText,
                    icon = MiuixIcons.Glass.Computer,
                    onClick = {
                        showMenu = false
                        onOpenTerminal()
                    },
                )
                GlassPopupItem(
                    text = openBrowserText,
                    icon = MiuixIcons.Glass.GlobalVpn,
                    onClick = {
                        showMenu = false
                        onOpenBrowser()
                    },
                )
                if (hasSpeechPlayback) {
                    GlassPopupItem(
                        text = autoReadText,
                        icon = if (autoReadEnabled) MiuixIcons.Glass.VolumeUp else MiuixIcons.Glass.VolumeOff,
                        onClick = {
                            showMenu = false
                            speechSettings?.let { current ->
                                scope.launch {
                                    SpeechSettingsRepository.save(current.copy(chatAutoSpeak = !current.chatAutoSpeak))
                                }
                            }
                        },
                    )
                }
                GlassPopupItem(
                    text = stringResource(R.string.route_settings),
                    icon = MiuixIcons.Glass.SettingsFill,
                    onClick = {
                        showMenu = false
                        onOpenSettings()
                    },
                )
            }
        }
    }
}

@Composable
private fun titleForRoute(route: AppRoute?): String = when (route) {
    null -> stringResource(R.string.app_name)
    AppRoute.Chat -> ""
    AppRoute.Autonomy -> stringResource(R.string.ui2_autonomy_title)
    is AppRoute.Tasks -> stringResource(R.string.route_tasks)
    Capabilities -> stringResource(R.string.ui2_capability_title)
    AppRoute.Terminal -> stringResource(R.string.route_terminal)
    AppRoute.WebToolsSettings -> stringResource(R.string.web_tools_settings_title)
    AppRoute.ImageGenSettings -> stringResource(R.string.image_gen_settings_title)
    AppRoute.ImageGenGallery -> stringResource(R.string.image_gen_gallery_title)
    AppRoute.Skills -> stringResource(R.string.route_skills)
    is AppRoute.CapabilityDetail -> stringResource(R.string.ui2_capability_detail_title)
    is AppRoute.TaskDetail -> stringResource(R.string.route_scheduled_task_detail)
    is AppRoute.ScheduledTaskEditor -> stringResource(
        if (route.taskId.isNullOrBlank()) R.string.route_scheduled_task_new else R.string.route_scheduled_task_edit,
    )
    AppRoute.Subagents -> stringResource(R.string.ui_misc_route_subagents)
    AppRoute.ModelAssignment -> stringResource(R.string.model_assignment_title)
    AppRoute.Characters -> stringResource(R.string.conversation_dock_characters)
    is AppRoute.CharacterDetail -> stringResource(R.string.ui_misc_route_character_detail)
    is AppRoute.CharacterEditor -> stringResource(R.string.ui_misc_route_character_editor)
    AppRoute.CharacterPersona -> stringResource(R.string.ui_misc_route_character_persona)
    is AppRoute.CharacterMemory -> stringResource(R.string.ui_misc_route_character_memory)
    AppRoute.SystemHealth -> stringResource(R.string.system_health_title)
    AppRoute.Settings -> stringResource(R.string.route_settings)
    AppRoute.SpeechSettings -> stringResource(R.string.speech_settings_title)
    AppRoute.AppearanceSettings -> stringResource(R.string.appearance_title)
    AppRoute.DataBackup -> stringResource(R.string.data_backup_title)
    AppRoute.Memory -> stringResource(R.string.route_memory)
    AppRoute.CompanionOverview -> stringResource(R.string.ui2_companion_overview)
    AppRoute.CompanionLife -> stringResource(R.string.companion_life_title)
    AppRoute.CompanionRelationships -> stringResource(R.string.companion_relationship_title)
    AppRoute.CompanionPersonMemory -> stringResource(R.string.person_memory_title)
    AppRoute.CompanionProactive -> stringResource(R.string.companion_proactive_settings)
    AppRoute.LinuxEnvironment -> stringResource(R.string.route_linux_environment)
    AppRoute.Workspace -> stringResource(R.string.capability_workspace)
    AppRoute.SharedFolders -> stringResource(R.string.route_shared_folders)
    is AppRoute.LinuxFiles -> stringResource(R.string.route_linux_files)
    AppRoute.ModelProviders -> stringResource(R.string.route_model_providers)
    AppRoute.CommunityCatalog -> stringResource(R.string.catalog_i18n_title)
    is AppRoute.CommunityCatalogProvider -> stringResource(R.string.catalog_i18n_select_models)
    AppRoute.McpServers -> stringResource(R.string.route_mcp_servers)
    is AppRoute.McpServerDetail -> stringResource(R.string.route_mcp_server_detail)
    AppRoute.DshPlugins -> stringResource(R.string.route_dsh_plugins)
    AppRoute.DshPluginMarket -> stringResource(R.string.route_dsh_plugin_market)
    is AppRoute.ModelProviderDetail -> stringResource(R.string.route_provider_details)
    is AppRoute.ModelProviderNew -> stringResource(R.string.route_new_provider)
}
