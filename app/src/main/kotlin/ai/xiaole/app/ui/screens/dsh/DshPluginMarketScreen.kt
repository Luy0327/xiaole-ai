package ai.xiaole.app.ui.screens.dsh

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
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
import ai.xiaole.app.data.dsh.DshPluginManifest
import ai.xiaole.app.data.dsh.DshPluginManifestResult
import ai.xiaole.app.data.dsh.DshPluginMarketLanguage
import ai.xiaole.app.data.dsh.DshPluginMarketPlugin
import ai.xiaole.app.data.dsh.DshPluginMarketRepository
import ai.xiaole.app.data.dsh.DshPluginMarketSnapshot
import ai.xiaole.app.data.dsh.DshPluginRuntimeFactory
import ai.xiaole.app.data.dsh.DshPluginTaskKind
import ai.xiaole.app.data.dsh.DshPluginTaskQueue
import ai.xiaole.app.data.dsh.DshPluginTaskStatus
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.TopBarActionButton
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenActionRow
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.design.LumenPageSection
import ai.xiaole.app.ui.design.LumenSectionLabel
import ai.xiaole.app.ui.design.LumenSettingRow
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.DshHostStatus
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Refresh

@Composable
internal fun DshPluginMarketScreen(
    context: Context,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val runtimeFactory = remember(context) { DshPluginRuntimeFactory(context) }
    val runtime = remember(runtimeFactory) { runtimeFactory.create() }
    val marketRepository = remember(context) { DshPluginMarketRepository(context) }
    val taskQueue = remember { DshPluginTaskQueue(scope) }
    val taskList by taskQueue.tasks.collectAsState()

    var hostStatus by remember { mutableStateOf<DshHostStatus>(DshHostStatus.Unknown) }
    var isLoadingHost by remember { mutableStateOf(false) }
    var marketSnapshot by remember { mutableStateOf<DshPluginMarketSnapshot?>(null) }
    var isLoadingMarket by remember { mutableStateOf(false) }
    var marketError by remember { mutableStateOf<String?>(null) }
    var marketVisibleCount by remember { mutableIntStateOf(12) }
    var marketCategoryIndex by remember { mutableIntStateOf(0) }
    var marketDetail by remember { mutableStateOf<DshPluginMarketPlugin?>(null) }
    val marketSearchState = remember { TextFieldState() }

    var showInstallDialog by remember { mutableStateOf(false) }
    var showInstallConfirm by remember { mutableStateOf(false) }
    var installTypeIndex by remember { mutableIntStateOf(0) }
    var installSource by remember { mutableStateOf("") }
    var installManifest by remember { mutableStateOf<DshPluginManifest?>(null) }
    var installDisplayName by remember { mutableStateOf<String?>(null) }
    var isInstalling by remember { mutableStateOf(false) }
    val installSourceState = remember { TextFieldState() }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val operationPending = isLoadingHost || isInstalling || taskList.any {
        it.status == DshPluginTaskStatus.QUEUED || it.status == DshPluginTaskStatus.RUNNING
    }
    val hostReady = hostStatus is DshHostStatus.Ready

    suspend fun reloadHost() {
        runCatching { runtime.getHostStatus().toUiStatus() }
            .onSuccess { hostStatus = it }
            .onFailure { failure ->
                hostStatus = DshHostStatus.Failed(
                    profile = "dsh",
                    stage = "status",
                    error = failure.message ?: context.getString(R.string.dsh_error_read_host),
                )
            }
    }

    suspend fun loadMarket(forceRefresh: Boolean) {
        isLoadingMarket = true
        marketError = null
        if (forceRefresh) marketVisibleCount = 12
        marketRepository.load(DshPluginMarketLanguage.ZH, forceRefresh = forceRefresh)
            .onSuccess { marketSnapshot = it }
            .onFailure { marketError = it.message ?: context.getString(R.string.dsh_error_market_load) }
        isLoadingMarket = false
    }

    LaunchedEffect(runtime) { reloadHost() }
    LaunchedEffect(marketRepository) { loadMarket(forceRefresh = false) }

    val refreshMarket: () -> Unit = {
        if (!isLoadingMarket) scope.launch { loadMarket(forceRefresh = true) }
    }

    val onPrepareHost: () -> Unit = {
        if (!isLoadingHost) {
            scope.launch {
                isLoadingHost = true
                hostStatus = DshHostStatus.Preparing
                val task = taskQueue.submit(
                    DshPluginTaskKind.PREPARE_HOST,
                    context.getString(R.string.dsh_task_prepare_host),
                ) { runtimeFactory.ensureHost() }
                runCatching { task.await() }
                    .onSuccess { result ->
                        hostStatus = result.toUiStatus()
                        if (result is DshHostEnsureResult.AlreadyReady || result is DshHostEnsureResult.Installed) {
                            reloadHost()
                        }
                    }
                    .onFailure { failure ->
                        hostStatus = DshHostStatus.Failed(
                            profile = "dsh",
                            stage = "prepare",
                            error = failure.message ?: context.getString(R.string.dsh_error_host_prepare),
                        )
                    }
                isLoadingHost = false
            }
        }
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

    val onInstallPlugin: () -> Unit = {
        installSource = ""
        installDisplayName = null
        installSourceState.edit { replace(0, length, "") }
        installManifest = null
        showInstallDialog = true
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
                val task = taskQueue.submit(
                    DshPluginTaskKind.INSTALL,
                    context.getString(R.string.dsh_task_install_plugin, installDisplayName ?: installSource),
                ) {
                    runtime.install("web", installSource, installManifest)
                    runtime.refreshInstalled("web", installSource)
                }
                runCatching { task.await() }
                    .onSuccess {
                        taskQueue.markRestartRequired(
                            task.id,
                            context.getString(R.string.dsh_process_restart_required),
                        )
                        reloadHost()
                    }
                    .onFailure { failure ->
                        errorMessage = failure.message ?: context.getString(R.string.dsh_error_install_failed)
                    }
                isInstalling = false
            }
        }
    }

    val market = marketSnapshot
    val categoryKeys = market?.categories.orEmpty()
    val categoryLabels = listOf(stringResource(R.string.dsh_market_all_categories)) +
        categoryKeys.map { localizedMarketCategory(it) }
    val selectedCategory = categoryKeys.getOrNull(marketCategoryIndex - 1)
    val filteredMarketItems = market?.filter(
        query = marketSearchState.text.toString(),
        category = selectedCategory,
    ).orEmpty()
    val marketItems = filteredMarketItems.take(marketVisibleCount)

    ScaffoldPage(
        title = stringResource(R.string.route_dsh_plugin_market),
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Glass.Refresh,
                contentDescription = stringResource(R.string.dsh_market_refresh),
                enabled = !isLoadingMarket,
                onClick = refreshMarket,
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()
            GlassDialog(
                show = showInstallDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.dsh_market_source_install),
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
                    GlassTextField(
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
                    installDisplayName?.let { append("\n\n").append(it) }
                    if (preview != null) {
                        append("\n\n").append(preview.name).append(" · ").append(preview.version)
                        if (preview.description.isNotBlank()) append("\n").append(preview.description)
                    }
                },
                onDismissRequest = { if (!isInstalling) showInstallConfirm = false },
            ) {
                LumenDialogActions(
                    confirmText = if (isInstalling) stringResource(R.string.dsh_install_installing)
                    else stringResource(R.string.dsh_plugin_install),
                    confirmEnabled = !isInstalling,
                    onCancel = { showInstallConfirm = false },
                    onConfirm = onConfirmInstall,
                )
            }

            marketDetail?.let { plugin ->
                GlassDialog(
                    show = true,
                    backdrop = overlayBackdrop,
                    title = plugin.displayName,
                    summary = buildString {
                        append(plugin.description.ifBlank { context.getString(R.string.dsh_market_no_description) })
                        append("\n\n")
                        append(localizedMarketCategory(plugin.category))
                        plugin.version?.let { append(" · ").append(it) }
                        append(" · ★").append(plugin.stars)
                        append("\n").append(stringResource(R.string.dsh_market_stats, plugin.stars.toInt(), plugin.forks.toInt()))
                        plugin.repository?.let { append("\n").append(it) }
                        if (plugin.features.isNotEmpty()) append("\n\n").append(plugin.features.joinToString(" · "))
                    },
                    onDismissRequest = { marketDetail = null },
                ) {
                    LumenDialogActions(
                        confirmText = if (plugin.webInstallable) stringResource(R.string.dsh_market_install)
                        else stringResource(R.string.dsh_market_manual),
                        confirmEnabled = !operationPending && hostReady && plugin.webInstallable,
                        onCancel = { marketDetail = null },
                        onConfirm = {
                            marketDetail = null
                            onInstallMarketPlugin(plugin)
                        },
                    )
                }
            }

            errorMessage?.let { message ->
                GlassDialog(
                    show = true,
                    backdrop = overlayBackdrop,
                    title = stringResource(R.string.dsh_install_failed),
                    summary = message,
                    onDismissRequest = { errorMessage = null },
                ) {
                    LumenDialogActions(
                        confirmText = stringResource(R.string.action_close),
                        confirmEnabled = true,
                        onCancel = null,
                        onConfirm = { errorMessage = null },
                    )
                }
            }
        },
    ) {
        item(key = "market_hero") {
            LumenPageSection {
                Text(
                    text = stringResource(R.string.dsh_market_hero_title),
                    style = LumenType.Title2,
                    color = Lumen.colors.label1,
                )
                Text(
                    text = stringResource(R.string.dsh_market_hero_summary),
                    style = LumenType.Footnote,
                    color = Lumen.colors.label2,
                    modifier = Modifier.padding(top = LumenSpace.X4),
                )
            }
        }

        item(key = "market_host_label") {
            LumenSectionLabel(stringResource(R.string.dsh_host_status_title))
        }
        item(key = "market_host") {
            LumenPageSection {
                val hostTitle = when (val status = hostStatus) {
                    DshHostStatus.Unknown -> stringResource(R.string.dsh_host_unknown)
                    DshHostStatus.NotReady -> stringResource(R.string.dsh_host_not_ready)
                    DshHostStatus.Preparing -> stringResource(R.string.dsh_host_preparing)
                    is DshHostStatus.Ready -> stringResource(R.string.dsh_market_host_ready)
                    is DshHostStatus.EnvironmentNotReady -> stringResource(R.string.dsh_host_environment_not_ready)
                    is DshHostStatus.DependencyMissing -> stringResource(R.string.dsh_host_dependency_missing, status.profiles.joinToString())
                    is DshHostStatus.Failed -> stringResource(R.string.dsh_host_failed)
                }
                val hostSummary = when (val status = hostStatus) {
                    is DshHostStatus.Ready -> listOfNotNull(status.linuxDistribution, status.nodeVersion, status.dshVersion).joinToString(" · ")
                    is DshHostStatus.EnvironmentNotReady -> status.message
                    is DshHostStatus.DependencyMissing -> stringResource(R.string.dsh_host_prepare_summary)
                    is DshHostStatus.Failed -> status.error.ifBlank { stringResource(R.string.dsh_error_host_incomplete) }
                    DshHostStatus.NotReady, DshHostStatus.Unknown, DshHostStatus.Preparing -> stringResource(R.string.dsh_market_host_required)
                }
                LumenSettingRow(
                    title = hostTitle,
                    summary = hostSummary,
                    trailing = {
                        when {
                            isLoadingHost -> InfiniteProgressIndicator(size = 20.dp)
                            hostReady -> Text(
                                text = stringResource(R.string.dsh_profile_current, "web"),
                                style = LumenType.Caption,
                                color = Lumen.colors.label2,
                            )
                        }
                    },
                )
                if (!hostReady) {
                    TextButton(
                        text = stringResource(R.string.dsh_host_prepare),
                        enabled = !operationPending,
                        onClick = onPrepareHost,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item(key = "market_search_label") {
            LumenSectionLabel(stringResource(R.string.dsh_market_title))
        }
        item(key = "market_search") {
            LumenPageSection {
                GlassTextField(
                    state = marketSearchState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = stringResource(R.string.dsh_market_search),
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.dsh_market_category),
                    items = categoryLabels,
                    selectedIndex = marketCategoryIndex.coerceIn(0, categoryLabels.lastIndex.coerceAtLeast(0)),
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { marketCategoryIndex = it },
                )
                when {
                    isLoadingMarket -> Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = LumenSpace.X16),
                        contentAlignment = Alignment.Center,
                    ) { InfiniteProgressIndicator(size = 22.dp) }
                    marketError != null && market == null -> Text(
                        text = marketError.orEmpty(),
                        style = LumenType.Footnote,
                        color = Lumen.colors.status.error,
                    )
                    marketItems.isEmpty() -> Text(
                        text = stringResource(R.string.dsh_market_empty),
                        style = LumenType.Footnote,
                        color = Lumen.colors.label2,
                        modifier = Modifier.padding(vertical = LumenSpace.X12),
                    )
                    else -> marketItems.forEach { plugin ->
                        LumenSettingRow(
                            title = plugin.displayName,
                            summary = buildString {
                                append(localizedMarketCategory(plugin.category))
                                plugin.version?.let { append(" · ").append(it) }
                                append(" · ★").append(plugin.stars)
                                append("\n").append(plugin.description.ifBlank { context.getString(R.string.dsh_market_no_description) })
                            },
                            enabled = !operationPending,
                            onClick = { marketDetail = plugin },
                            trailing = {
                                TextButton(
                                    text = if (plugin.webInstallable) stringResource(R.string.dsh_market_install)
                                    else stringResource(R.string.dsh_market_manual),
                                    enabled = hostReady && !operationPending && plugin.webInstallable,
                                    onClick = { onInstallMarketPlugin(plugin) },
                                )
                            },
                        )
                    }
                }
                if (marketItems.size < filteredMarketItems.size) {
                    TextButton(
                        text = stringResource(R.string.dsh_market_load_more),
                        enabled = !operationPending,
                        onClick = { marketVisibleCount += 12 },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                market?.let {
                    Text(
                        text = stringResource(R.string.dsh_market_stats, it.stats.total, it.stats.verified),
                        style = LumenType.Caption,
                        color = Lumen.colors.label3,
                    )
                }
            }
        }

        item(key = "market_source_label") {
            LumenSectionLabel(stringResource(R.string.dsh_market_source_install))
        }
        item(key = "market_source") {
            LumenPageSection {
                LumenActionRow(
                    title = stringResource(R.string.dsh_market_source_install),
                    summary = stringResource(R.string.dsh_market_source_install_summary),
                    enabled = hostReady && !operationPending,
                    onClick = onInstallPlugin,
                )
            }
        }

        taskList.lastOrNull()?.let { task ->
            if (task.status != DshPluginTaskStatus.SUCCEEDED && task.status != DshPluginTaskStatus.CANCELLED) {
                item(key = "market_task") {
                    LumenPageSection {
                        LumenSettingRow(
                            title = stringResource(R.string.dsh_task_queue),
                            summary = "${task.label} · ${task.status.localizedLabel()}",
                            trailing = {
                                if (task.status == DshPluginTaskStatus.QUEUED || task.status == DshPluginTaskStatus.RUNNING) {
                                    InfiniteProgressIndicator(size = 20.dp)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
