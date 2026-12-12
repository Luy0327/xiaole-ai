package ai.xiaole.app.ui.screens.dsh

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.data.dsh.DshHostEnsureResult
import ai.xiaole.app.data.dsh.DshHostStatusInfo
import ai.xiaole.app.data.dsh.DshInstalledPlugin
import ai.xiaole.app.data.dsh.DshPluginManifest
import ai.xiaole.app.data.dsh.DshPluginManifestResult
import ai.xiaole.app.data.dsh.DshPluginMarketLanguage
import ai.xiaole.app.data.dsh.DshPluginMarketPlugin
import ai.xiaole.app.data.dsh.DshPluginMarketRepository
import ai.xiaole.app.data.dsh.DshPluginMarketSnapshot
import ai.xiaole.app.data.dsh.DshPluginProcessHandle
import ai.xiaole.app.data.dsh.DshPluginRuntime
import ai.xiaole.app.data.dsh.DshPluginRuntimeFactory
import ai.xiaole.app.data.dsh.DshPluginTaskKind
import ai.xiaole.app.data.dsh.DshPluginTaskQueue
import ai.xiaole.app.data.dsh.DshPluginTaskStatus
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.DshHostStatus
import ai.xiaole.app.ui.model.DshPluginItemUi
import ai.xiaole.app.ui.model.localizedDisplayText
import ai.xiaole.app.ui.navigation.AppRoute
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import ai.xiaole.app.ui.components.TopBarActionButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Refresh

/**
 * DSH 插件管理界面。
 *
 * 遵循琉光 Lumen Glass v2 设计系统，使用现有组件（ScaffoldPage、Card、GlassDialog 等）。
 */
@Composable
fun DshPluginsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val runtimeFactory = remember(context) { DshPluginRuntimeFactory(context) }
    val runtime = remember(runtimeFactory) { runtimeFactory.create() }
    val marketRepository = remember(context) { DshPluginMarketRepository(context) }
    val taskQueue = remember { DshPluginTaskQueue(scope) }
    val taskList by taskQueue.tasks.collectAsState()

    var hostStatus by remember { mutableStateOf<DshHostStatus>(DshHostStatus.Unknown) }
    var currentProfile by remember { mutableStateOf("web") }
    var plugins by remember { mutableStateOf<List<DshPluginItemUi>>(emptyList()) }
    var isLoadingHost by remember { mutableStateOf(false) }
    var isLoadingPlugins by remember { mutableStateOf(false) }
    var busyPluginPackage by remember { mutableStateOf<String?>(null) }
    var dshProcess by remember { mutableStateOf<DshPluginProcessHandle?>(null) }
    var dshProcessAlive by remember { mutableStateOf(false) }
    var showInstallDialog by remember { mutableStateOf(false) }
    var showInstallConfirm by remember { mutableStateOf(false) }
    var installTypeIndex by remember { mutableIntStateOf(0) }
    var installSource by remember { mutableStateOf("") }
    var installManifest by remember { mutableStateOf<DshPluginManifest?>(null) }
    var installDisplayName by remember { mutableStateOf<String?>(null) }
    var isInstalling by remember { mutableStateOf(false) }
    val installSourceState = remember { TextFieldState() }
    var marketSnapshot by remember { mutableStateOf<DshPluginMarketSnapshot?>(null) }
    var isLoadingMarket by remember { mutableStateOf(false) }
    var marketError by remember { mutableStateOf<String?>(null) }
    var restartRequired by remember { mutableStateOf(false) }

    // Dialog 状态
    var uninstallTarget by remember { mutableStateOf<DshPluginItemUi?>(null) }
    var retainedUninstallTarget by remember { mutableStateOf<DshPluginItemUi?>(null) }
    if (uninstallTarget != null) retainedUninstallTarget = uninstallTarget

    var detailTarget by remember { mutableStateOf<DshPluginItemUi?>(null) }
    var retainedDetailTarget by remember { mutableStateOf<DshPluginItemUi?>(null) }
    if (detailTarget != null) retainedDetailTarget = detailTarget

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retainedErrorMessage by remember { mutableStateOf<String?>(null) }
    if (errorMessage != null) retainedErrorMessage = errorMessage

    val operationPending = isLoadingHost || isLoadingPlugins || isInstalling || busyPluginPackage != null

    suspend fun reloadPlugins() {
        isLoadingPlugins = true
        runCatching {
            plugins = runtime.getInstalledPlugins(currentProfile).map { it.toUi(marketSnapshot) }
        }.onFailure { failure ->
            errorMessage = failure.message ?: context.getString(R.string.dsh_error_read_plugins)
        }
        isLoadingPlugins = false
    }

    suspend fun reloadHost() {
        runCatching { runtime.getHostStatus().toUiStatus() }
            .onSuccess { status ->
                hostStatus = status
                if (status is DshHostStatus.Ready) reloadPlugins()
            }
            .onFailure { failure ->
                hostStatus = DshHostStatus.Failed("host", "status", failure.message ?: context.getString(R.string.dsh_error_read_host))
            }
    }

    LaunchedEffect(runtime, currentProfile) {
        reloadHost()
    }

    LaunchedEffect(marketRepository) {
        isLoadingMarket = true
        marketRepository.load(DshPluginMarketLanguage.ZH)
            .onSuccess { marketSnapshot = it }
            .onFailure { marketError = it.message ?: context.getString(R.string.dsh_error_market_load) }
        isLoadingMarket = false
    }

    LaunchedEffect(marketSnapshot) {
        if (marketSnapshot != null && hostStatus is DshHostStatus.Ready) reloadPlugins()
    }

    val refreshMarket: () -> Unit = {
        if (!isLoadingMarket) {
            scope.launch {
                isLoadingMarket = true
                marketError = null
                marketRepository.load(DshPluginMarketLanguage.ZH, forceRefresh = true)
                    .onSuccess { marketSnapshot = it }
                    .onFailure { marketError = it.message ?: context.getString(R.string.dsh_error_market_refresh) }
                isLoadingMarket = false
            }
        }
    }

    val onPrepareHost: () -> Unit = {
        if (!isLoadingHost) {
            scope.launch {
                isLoadingHost = true
                hostStatus = DshHostStatus.Preparing
                val task = taskQueue.submit(DshPluginTaskKind.PREPARE_HOST, context.getString(R.string.dsh_task_prepare_host)) {
                    runtimeFactory.ensureHost()
                }
                runCatching { task.await() }
                    .onSuccess { result ->
                        hostStatus = result.toUiStatus()
                        if (result is DshHostEnsureResult.AlreadyReady || result is DshHostEnsureResult.Installed) {
                            reloadHost()
                        }
                    }
                    .onFailure { failure ->
                        hostStatus = DshHostStatus.Failed("dsh", "prepare", failure.message ?: context.getString(R.string.dsh_error_host_prepare))
                    }
                isLoadingHost = false
            }
        }
    }

    val onTogglePlugin: (DshPluginItemUi, Boolean) -> Unit = { plugin, enabled ->
        if (!operationPending) {
            scope.launch {
                busyPluginPackage = plugin.packageName
                val task = taskQueue.submit(DshPluginTaskKind.TOGGLE, context.getString(R.string.dsh_task_update_plugin, plugin.name)) {
                    runtime.setEnabled(currentProfile, plugin.packageName, enabled)
                }
                runCatching { task.await() }
                    .onSuccess { reloadPlugins() }
                    .onFailure { failure -> errorMessage = failure.message ?: context.getString(R.string.dsh_error_plugin_state) }
                restartRequired = true
                busyPluginPackage = null
            }
        }
    }

    val onUninstallPlugin: (DshPluginItemUi) -> Unit = { plugin ->
        if (!operationPending) {
            scope.launch {
                busyPluginPackage = plugin.packageName
                val task = taskQueue.submit(DshPluginTaskKind.REMOVE, context.getString(R.string.dsh_task_remove_plugin, plugin.name)) {
                    runtime.remove(currentProfile, plugin.packageName)
                }
                runCatching { task.await() }
                    .onSuccess {
                        uninstallTarget = null
                        reloadPlugins()
                    }
                    .onFailure { failure -> errorMessage = failure.message ?: context.getString(R.string.dsh_error_uninstall_plugin) }
                restartRequired = true
                busyPluginPackage = null
            }
        }
    }

    val onInstallPlugin: () -> Unit = {
        installSource = ""
        installDisplayName = null
        installSourceState.edit { replace(0, length, "") }
        installManifest = null
        showInstallDialog = true
    }

    val onInstallMarketPlugin: (DshPluginMarketPlugin) -> Unit = { plugin ->
        if (!plugin.webInstallable) {
            errorMessage = context.getString(R.string.dsh_market_manual_install_only)
        } else {
            installSource = plugin.npmPackage.orEmpty()
            installDisplayName = plugin.displayName
            installManifest = null
            showInstallConfirm = true
        }
    }

    val onUpdatePlugin: (DshPluginItemUi) -> Unit = { plugin ->
        val marketPlugin = marketSnapshot?.plugins?.firstOrNull { candidate ->
            candidate.npmPackage == plugin.packageName || candidate.slug == plugin.packageName
        }
        if (marketPlugin != null) onInstallMarketPlugin(marketPlugin)
        else errorMessage = context.getString(R.string.dsh_error_update_source_missing)
    }

    val onRestartDsh: () -> Unit = {
        scope.launch {
            runCatching {
                dshProcess?.stop()
                dshProcess = runtime.start(currentProfile)
                dshProcessAlive = dshProcess?.isAlive == true
                restartRequired = false
            }.onFailure { failure -> errorMessage = failure.message ?: context.getString(R.string.dsh_error_restart) }
        }
    }

    val onStartDsh: () -> Unit = {
        if (!operationPending && !dshProcessAlive) {
            scope.launch {
                runCatching { runtime.start(currentProfile) }
                    .onSuccess { handle ->
                        dshProcess = handle
                        dshProcessAlive = handle.isAlive
                        restartRequired = false
                    }
                    .onFailure { failure -> errorMessage = failure.message ?: context.getString(R.string.dsh_error_start) }
            }
        }
    }

    val onStopDsh: () -> Unit = {
        val handle = dshProcess
        if (handle != null) {
            scope.launch {
                runCatching { handle.stop() }
                    .onSuccess {
                        dshProcess = null
                        dshProcessAlive = false
                    }
                    .onFailure { failure -> errorMessage = failure.message ?: context.getString(R.string.dsh_error_stop) }
            }
        }
    }

    val onCheckInstall: () -> Unit = {
        val source = installSourceState.text.toString().trim().let { value ->
            if (installTypeIndex == 3) value.removePrefix("file:") else value
        }
        if (source.isBlank()) {
            errorMessage = context.getString(R.string.dsh_error_source_blank)
        } else {
            scope.launch {
                installSource = source
                installManifest = null
                if (installTypeIndex == 3) {
                    when (val result = runtime.parseManifest(source)) {
                        is DshPluginManifestResult.Success -> installManifest = result.manifest
                        is DshPluginManifestResult.Error -> {
                            errorMessage = result.message
                            return@launch
                        }
                    }
                }
                showInstallDialog = false
                showInstallConfirm = true
            }
        }
    }

    val onConfirmInstall: () -> Unit = {
        if (!isInstalling) {
            scope.launch {
                isInstalling = true
                showInstallConfirm = false
                val task = taskQueue.submit(DshPluginTaskKind.INSTALL, context.getString(R.string.dsh_task_install_plugin, installDisplayName ?: installSource)) {
                    runtime.install(currentProfile, installSource, installManifest)
                    runtime.refreshInstalled(currentProfile, installSource)
                }
                runCatching { task.await() }.onSuccess {
                    taskQueue.markRestartRequired(task.id, context.getString(R.string.dsh_process_restart_required))
                    restartRequired = true
                    reloadPlugins()
                }.onFailure { failure ->
                    errorMessage = failure.message ?: context.getString(R.string.dsh_error_install_failed)
                }
                isInstalling = false
            }
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.route_dsh_plugins),
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Glass.Refresh,
                contentDescription = stringResource(R.string.dsh_market_refresh),
                onClick = refreshMarket,
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()

            GlassDialog(
                show = showInstallDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_plugin_install),
                onDismissRequest = { if (!isInstalling) showInstallDialog = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(LumenSpace.X12),
                ) {
                    GlassDropdownPreference(
                        title = stringResource(R.string.dsh_install_source_type),
                        items = listOf(
                            stringResource(R.string.dsh_install_source_npm),
                            stringResource(R.string.dsh_install_source_github),
                            stringResource(R.string.dsh_install_source_git),
                            stringResource(R.string.dsh_install_source_local),
                        ),
                        selectedIndex = installTypeIndex,
                        enabled = !isInstalling,
                        backdrop = overlayBackdrop,
                        onSelectedIndexChange = { installTypeIndex = it },
                    )
                    top.yukonga.miuix.kmp.glass.GlassTextField(
                        state = installSourceState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = stringResource(R.string.dsh_install_source_input),
                        enabled = !isInstalling,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.dsh_install_confirm_summary),
                        style = LumenType.Footnote,
                        color = Lumen.colors.label2,
                    )
                    LumenDialogActions(
                        confirmText = stringResource(R.string.dsh_plugin_install),
                        confirmEnabled = !isInstalling,
                        onCancel = { showInstallDialog = false },
                        onConfirm = onCheckInstall,
                    )
                }
            }

            val preview = installManifest
            GlassDialog(
                show = showInstallConfirm,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_install_confirm_title),
                summary = buildString {
                    append(stringResource(R.string.dsh_install_confirm_summary))
                    installDisplayName?.let {
                        append("\n\n")
                        append(it)
                    }
                    if (preview != null) {
                        append("\n\n")
                        append(preview.name)
                        append(" · ")
                        append(preview.version)
                        if (preview.description.isNotBlank()) {
                            append("\n")
                            append(preview.description)
                        }
                    }
                },
                onDismissRequest = { if (!isInstalling) showInstallConfirm = false },
            ) {
                LumenDialogActions(
                    confirmText = if (isInstalling) {
                        stringResource(R.string.dsh_install_installing)
                    } else {
                        stringResource(R.string.dsh_plugin_install)
                    },
                    confirmEnabled = !isInstalling,
                    onCancel = { showInstallConfirm = false },
                    onConfirm = onConfirmInstall,
                )
            }

            // 卸载确认 Dialog
            val activeUninstall = uninstallTarget ?: retainedUninstallTarget
            GlassDialog(
                show = uninstallTarget != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_plugin_uninstall_confirm_title),
                summary = activeUninstall?.let { plugin ->
                    stringResource(R.string.dsh_plugin_uninstall_confirm_summary, plugin.name)
                },
                onDismissRequest = { uninstallTarget = null },
                onDismissFinished = { if (uninstallTarget == null) retainedUninstallTarget = null },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.dsh_plugin_uninstall),
                    destructive = true,
                    confirmEnabled = !operationPending && activeUninstall != null,
                    onCancel = { uninstallTarget = null },
                    onConfirm = {
                        val target = activeUninstall
                        if (target != null) onUninstallPlugin(target)
                    },
                )
            }

            // 插件详情 Dialog
            val activeDetail = detailTarget ?: retainedDetailTarget
            GlassDialog(
                show = detailTarget != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_plugin_detail_title),
                summary = activeDetail?.let { plugin ->
                    buildString {
                        append("${stringResource(R.string.dsh_plugin_detail_name)}: ${plugin.name}\n")
                        append("${stringResource(R.string.dsh_plugin_detail_version)}: ${plugin.version}\n")
                        append("${stringResource(R.string.dsh_plugin_detail_source)}: ${plugin.source.localizedDisplayText()}\n")
                        if (plugin.description.isNotBlank()) {
                            append("${stringResource(R.string.dsh_plugin_detail_description)}: ${plugin.description}\n")
                        }
                        plugin.nodeEngine?.let {
                            append("${stringResource(R.string.dsh_plugin_detail_node_engine)}: $it\n")
                        }
                        append("${stringResource(R.string.dsh_plugin_detail_bundle)}: ${if (plugin.hasBundle) "✓" else "✗"}\n")
                        if (plugin.bundleFiles.isNotEmpty()) {
                            append("${stringResource(R.string.dsh_plugin_detail_bundle_files)}: ${plugin.bundleFiles.joinToString(", ")}\n")
                        }
                        append("${stringResource(R.string.dsh_plugin_detail_client)}: ${if (plugin.hasClient) "✓" else "✗"}")
                        if (plugin.hasClient) {
                            plugin.clientPlatform?.let { append("\n${stringResource(R.string.dsh_plugin_detail_client_platform)}: $it") }
                            plugin.clientEntry?.let { append("\n${stringResource(R.string.dsh_plugin_detail_client_entry)}: $it") }
                            if (plugin.clientInjects.isNotEmpty()) {
                                append("\n${stringResource(R.string.dsh_plugin_detail_client_injects)}: ${plugin.clientInjects.joinToString(", ")}")
                            }
                            append("\n${stringResource(R.string.dsh_plugin_detail_client_note)}")
                        }
                        if (plugin.marketRepository != null) {
                            append("\n${stringResource(R.string.dsh_market_repository)}: ${plugin.marketRepository}")
                            append("\n${stringResource(R.string.dsh_market_stats, plugin.marketStars.toInt(), plugin.marketForks.toInt())}")
                            if (plugin.marketFeatures.isNotEmpty()) {
                                append("\n${plugin.marketFeatures.joinToString(" · ")}")
                            }
                        }
                        if (plugin.updateAvailable) {
                            append("\n${stringResource(R.string.dsh_plugin_update_available)}")
                        }
                    }
                },
                onDismissRequest = { detailTarget = null },
                onDismissFinished = { if (detailTarget == null) retainedDetailTarget = null },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.action_close),
                    confirmEnabled = true,
                    onCancel = null,
                    onConfirm = { detailTarget = null },
                )
            }

            // 错误 Dialog
            val activeError = errorMessage ?: retainedErrorMessage
            GlassDialog(
                show = errorMessage != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_install_failed),
                summary = activeError,
                onDismissRequest = { errorMessage = null },
                onDismissFinished = { if (errorMessage == null) retainedErrorMessage = null },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.action_close),
                    confirmEnabled = true,
                    onCancel = null,
                    onConfirm = { errorMessage = null },
                )
            }
        },
    ) {
        // Host 状态区域
        item(key = "host_status_title") {
            SmallTitle(stringResource(R.string.dsh_host_status_title))
        }
        item(key = "host_status") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
            ) {
                when (val status = hostStatus) {
                    is DshHostStatus.Unknown -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_unknown),
                            summary = stringResource(R.string.dsh_host_prepare_summary),
                        )
                    }
                    is DshHostStatus.NotReady -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_not_ready),
                            summary = stringResource(R.string.dsh_host_prepare_summary),
                        )
                        TextButton(
                            text = stringResource(R.string.dsh_host_prepare),
                            enabled = !operationPending,
                            onClick = onPrepareHost,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is DshHostStatus.EnvironmentNotReady -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_environment_not_ready),
                            summary = status.message,
                        )
                    }
                    is DshHostStatus.DependencyMissing -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_dependency_missing, status.profiles.joinToString()),
                            summary = stringResource(R.string.dsh_host_prepare_summary),
                        )
                    }
                    is DshHostStatus.Preparing -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_preparing),
                            endActions = {
                                InfiniteProgressIndicator(size = 20.dp)
                            },
                        )
                    }
                    is DshHostStatus.Ready -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_ready),
                        )
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_linux_distribution),
                            summary = "${status.linuxDistribution} · ${status.executionBoundary}",
                        )
                        if (status.nodeVersion != null) {
                            BasicComponent(
                                title = stringResource(R.string.dsh_host_node_version),
                                summary = status.nodeVersion,
                            )
                        }
                        if (status.dshVersion != null) {
                            BasicComponent(
                                title = stringResource(R.string.dsh_host_dsh_version),
                                summary = status.dshVersion,
                            )
                        }
                        if (status.pnpmVersion != null) {
                            BasicComponent(
                                title = stringResource(R.string.dsh_host_pnpm_version),
                                summary = status.pnpmVersion,
                            )
                        }
                    }
                    is DshHostStatus.Failed -> {
                        BasicComponent(
                            title = stringResource(R.string.dsh_host_failed),
                            summary = "${status.profile} · ${status.stage} · ${status.error.ifBlank { stringResource(R.string.dsh_error_host_incomplete) }}",
                        )
                    }
                }
            }
        }

        taskList.lastOrNull()?.let { task ->
            if (task.status == DshPluginTaskStatus.QUEUED ||
                task.status == DshPluginTaskStatus.RUNNING ||
                task.status == DshPluginTaskStatus.FAILED ||
                task.status == DshPluginTaskStatus.RESTART_REQUIRED
            ) {
                item(key = "task_status") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LumenSpace.X12)
                            .padding(bottom = LumenSpace.X12),
                    ) {
                        BasicComponent(
                            title = stringResource(R.string.dsh_task_queue),
                            summary = "${task.label} · ${task.status.localizedLabel()}",
                            endActions = {
                                if (task.status == DshPluginTaskStatus.QUEUED || task.status == DshPluginTaskStatus.RUNNING) {
                                    InfiniteProgressIndicator(size = 20.dp)
                                }
                            },
                        )
                    }
                }
            }
        }

        // 当前先固定使用 DSH 默认 web profile；运行时已支持后续扩展自定义 profile。
        item(key = "profile_title") {
            SmallTitle(stringResource(R.string.dsh_profile_title))
        }
        item(key = "profile") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
            ) {
                BasicComponent(
                    title = stringResource(R.string.dsh_profile_current, currentProfile),
                    summary = stringResource(R.string.dsh_profile_web),
                )
            }
        }

        // 安装插件入口
        item(key = "market_entry_title") {
            SmallTitle(stringResource(R.string.dsh_market_title))
        }
        item(key = "market_entry") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.dsh_market_title),
                    summary = stringResource(R.string.dsh_market_entry_summary),
                    enabled = !operationPending,
                    onClick = { onNavigate(AppRoute.DshPluginMarket) },
                )
            }
        }

        val hostReady = hostStatus is DshHostStatus.Ready
        item(key = "install_title") {
            SmallTitle(stringResource(R.string.dsh_plugin_install))
        }
        item(key = "install") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.dsh_plugin_install),
                    summary = stringResource(R.string.dsh_plugin_install_summary),
                    enabled = hostReady && !operationPending,
                    onClick = onInstallPlugin,
                )
            }
        }

        // 已安装插件列表
        if (plugins.isNotEmpty()) {
            item(key = "plugins_title") {
                SmallTitle(stringResource(R.string.dsh_plugins_installed_title))
            }
            item(key = "plugins") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LumenSpace.X12)
                        .padding(bottom = LumenSpace.X12),
                ) {
                    plugins.forEach { plugin ->
                        DshPluginSwitchRow(
                            plugin = plugin,
                            enabled = hostReady && !operationPending && busyPluginPackage != plugin.packageName,
                            onToggle = { enabled -> onTogglePlugin(plugin, enabled) },
                            onViewDetail = { detailTarget = plugin },
                            onUninstall = { uninstallTarget = plugin },
                            onUpdate = { onUpdatePlugin(plugin) },
                        )
                    }
                }
            }
        }

        // Loading 状态
        if (isLoadingPlugins) {
            item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
            }
        }

        // 空状态
        if (plugins.isEmpty() && !isLoadingPlugins && hostReady) {
            item(key = "empty") {
                LumenEmptyCard(
                    title = stringResource(R.string.dsh_plugins_empty),
                    summary = stringResource(R.string.dsh_plugins_empty_summary),
                    icon = Icons.Rounded.Extension,
                    action = {
                        TextButton(
                            text = stringResource(R.string.dsh_plugin_install),
                            enabled = !operationPending,
                            onClick = onInstallPlugin,
                        )
                    },
                )
            }
        }

        item(key = "process_title") {
            SmallTitle(stringResource(R.string.dsh_process_title))
        }
        item(key = "process") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
            ) {
                BasicComponent(
                    title = if (dshProcessAlive) {
                        stringResource(R.string.dsh_process_running)
                    } else {
                        stringResource(R.string.dsh_process_stopped)
                    },
                    summary = if (restartRequired) {
                        stringResource(R.string.dsh_process_restart_required)
                    } else {
                        stringResource(R.string.dsh_profile_current, currentProfile)
                    },
                )
                TextButton(
                    text = if (restartRequired) {
                        stringResource(R.string.dsh_process_restart)
                    } else if (dshProcessAlive) {
                        stringResource(R.string.dsh_process_stop)
                    } else {
                        stringResource(R.string.dsh_process_start)
                    },
                    enabled = hostReady && !operationPending,
                    onClick = if (restartRequired && dshProcessAlive) onRestartDsh
                    else if (dshProcessAlive) onStopDsh else onStartDsh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal fun DshHostStatusInfo.toUiStatus(): DshHostStatus = if (isReady) {
    DshHostStatus.Ready(
        linuxDistribution = linuxDistribution.orEmpty(),
        executionBoundary = executionBoundary.orEmpty(),
        nodeVersion = nodeVersion,
        dshVersion = dshVersion,
        pnpmVersion = pnpmVersion,
    )
} else if (!nodeInstalled && !dshInstalled) {
    DshHostStatus.NotReady
} else {
    DshHostStatus.Failed(
        profile = "dsh",
        stage = "status",
        error = "",
    )
}

internal fun DshHostEnsureResult.toUiStatus(): DshHostStatus = when (this) {
    DshHostEnsureResult.AlreadyReady,
    DshHostEnsureResult.Installed,
    -> DshHostStatus.Preparing
    is DshHostEnsureResult.EnvironmentNotReady -> DshHostStatus.EnvironmentNotReady(message)
    is DshHostEnsureResult.DependencyMissing -> DshHostStatus.DependencyMissing(profiles)
    is DshHostEnsureResult.Failed -> DshHostStatus.Failed(profile, stage, error)
}

private fun DshInstalledPlugin.toUi(
    market: DshPluginMarketSnapshot?,
): DshPluginItemUi {
    val marketPlugin = market?.plugins?.firstOrNull { candidate ->
        candidate.npmPackage == packageName || candidate.slug == packageName || candidate.displayName == name
    }
    return DshPluginItemUi(
    packageName = packageName,
    name = name,
    version = version,
    description = description,
    source = source.toUiSource(packageName),
    enabled = enabled,
    hasBundle = hasBundle,
    hasClient = hasClient,
    nodeEngine = nodeEngine,
    bundleFiles = bundleFiles,
    clientPlatform = clientPlatform,
    clientEntry = clientEntry,
    clientInjects = clientInjects,
        marketVersion = marketPlugin?.version,
        marketRepository = marketPlugin?.repository,
        marketStars = marketPlugin?.stars ?: 0,
        marketForks = marketPlugin?.forks ?: 0,
        marketFeatures = marketPlugin?.features.orEmpty(),
        marketVerification = marketPlugin?.verification,
        updateAvailable = marketPlugin?.version?.let { isNewerVersion(it, version) } == true,
    )
}

private fun isNewerVersion(candidate: String, installed: String): Boolean {
    val left = candidate.removePrefix("v").substringBefore('-').split('.')
    val right = installed.removePrefix("v").substringBefore('-').split('.')
    for (index in 0 until maxOf(left.size, right.size)) {
        val l = left.getOrNull(index)?.toIntOrNull() ?: 0
        val r = right.getOrNull(index)?.toIntOrNull() ?: 0
        if (l != r) return l > r
    }
    return false
}

private fun String.toUiSource(packageName: String): ai.xiaole.app.ui.model.DshPluginSource = when {
    startsWith("github:") -> ai.xiaole.app.ui.model.DshPluginSource.GitHub(
        removePrefix("github:").substringBefore('#'),
        substringAfter('#', "").ifBlank { null },
    )
    startsWith("git+") || startsWith("http://") || startsWith("https://") -> ai.xiaole.app.ui.model.DshPluginSource.Git(
        substringBefore('#'),
        substringAfter('#', "").ifBlank { null },
    )
    startsWith("file:") || startsWith("/") -> ai.xiaole.app.ui.model.DshPluginSource.Local(
        removePrefix("file:"),
    )
    else -> ai.xiaole.app.ui.model.DshPluginSource.Npm(packageName)
}

@Composable
internal fun localizedMarketCategory(category: String): String = when (category.lowercase()) {
    "tools" -> stringResource(R.string.dsh_market_category_tools)
    "interface" -> stringResource(R.string.dsh_market_category_interface)
    "memory" -> stringResource(R.string.dsh_market_category_memory)
    "session" -> stringResource(R.string.dsh_market_category_session)
    "model" -> stringResource(R.string.dsh_market_category_model)
    "workflow" -> stringResource(R.string.dsh_market_category_workflow)
    "connector" -> stringResource(R.string.dsh_market_category_connector)
    else -> category.ifBlank { stringResource(R.string.dsh_market_category_other) }
}

@Composable
internal fun DshPluginTaskStatus.localizedLabel(): String = when (this) {
    DshPluginTaskStatus.QUEUED -> stringResource(R.string.dsh_task_status_queued)
    DshPluginTaskStatus.RUNNING -> stringResource(R.string.dsh_task_status_running)
    DshPluginTaskStatus.SUCCEEDED -> stringResource(R.string.dsh_task_status_succeeded)
    DshPluginTaskStatus.FAILED -> stringResource(R.string.dsh_task_status_failed)
    DshPluginTaskStatus.CANCELLED -> stringResource(R.string.action_cancel)
    DshPluginTaskStatus.RESTART_REQUIRED -> stringResource(R.string.dsh_task_status_restart_required)
}
