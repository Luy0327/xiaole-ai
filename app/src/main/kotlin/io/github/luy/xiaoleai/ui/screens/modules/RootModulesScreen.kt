package io.github.luy.xiaoleai.ui.screens.modules

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.device.RootAccess
import io.github.luy.xiaoleai.agent.device.RootAccessState
import io.github.luy.xiaoleai.agent.root.RootModule
import io.github.luy.xiaoleai.agent.root.RootModuleEntry
import io.github.luy.xiaoleai.agent.root.RootModuleExporter
import io.github.luy.xiaoleai.agent.root.RootModulePhase
import io.github.luy.xiaoleai.agent.root.RootModuleState
import io.github.luy.xiaoleai.agent.root.RootModuleStore
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleActionRow
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.SettingsIcon
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.components.maple.SettingsGroupCard
import io.github.luy.xiaoleai.ui.screens.root.rootManagerDescription
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 模块：手机 Root 后可刷入的 Magisk / KernelSU / APatch 模块。
 *
 * 已安装模块来自 `/data/adb/modules` 的真实读取；安装、启停与卸载都由 [RootModuleStore] 持有，
 * 离开页面不中断。社区模块在“模块库”里浏览、下载与投稿。
 */
@Composable
internal fun RootModulesScreen(
    root: RootAccessState,
    onOpenCommunity: () -> Unit,
    onOpenHub: () -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val state by RootModuleStore.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberMapleHaptics()
    val scope = rememberCoroutineScope()
    var pendingInstall by remember { mutableStateOf<File?>(null) }
    var retainedInstall by remember { mutableStateOf<File?>(null) }
    if (pendingInstall != null) retainedInstall = pendingInstall
    var moduleInfo by remember { mutableStateOf<RootModule.PackageInfo?>(null) }
    var inspectError by remember { mutableStateOf<String?>(null) }
    var shareError by remember { mutableStateOf<String?>(null) }
    var shareBusyId by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<RootModuleEntry?>(null) }
    var retainedRemove by remember { mutableStateOf<RootModuleEntry?>(null) }
    if (removeTarget != null) retainedRemove = removeTarget
    var showReboot by remember { mutableStateOf(false) }
    var rebootError by remember { mutableStateOf<String?>(null) }
    var rebootRunning by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) { copyToCache(context, uri.toString()) }
            if (file == null) {
                inspectError = context.getString(R.string.maple_module_zip_unreadable)
                return@launch
            }
            val info = withContext(Dispatchers.IO) { RootModule.readPackage(file) }
            if (info == null) {
                file.delete()
                inspectError = context.getString(R.string.maple_module_zip_invalid)
                return@launch
            }
            inspectError = null
            moduleInfo = info
            pendingInstall = file
        }
    }

    LaunchedEffect(root.status, root.isChecking) {
        if (!root.isChecking) RootModuleStore.refresh(context)
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) RootModuleStore.refresh(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ScaffoldPage(
        title = stringResource(R.string.route_modules),
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.maple_module_refresh),
                enabled = !state.busy,
                onClick = { RootModuleStore.refresh(context, showProgress = true) },
            )
            TopBarActionButton(
                icon = MapleIcons.GridView,
                contentDescription = stringResource(R.string.community_center_entry),
                onClick = onOpenHub,
            )
            TopBarActionButton(
                icon = Icons.Rounded.Storefront,
                contentDescription = stringResource(R.string.maple_module_library_entry),
                onClick = onOpenCommunity,
            )
        },
        overlay = {
            val backdrop = currentGlassOverlayBackdrop()
            val activeInfo = moduleInfo
            GlassDialog(
                show = pendingInstall != null,
                backdrop = backdrop,
                title = stringResource(R.string.maple_module_install_title),
                summary = activeInfo?.let {
                    stringResource(R.string.maple_module_install_summary, it.name, it.version.ifBlank { "-" })
                },
                onDismissRequest = {
                    // ZIP 尚未交给 Store，仍由页面负责回收。
                    pendingInstall?.delete()
                    pendingInstall = null
                },
                onDismissFinished = {
                    if (pendingInstall == null) {
                        retainedInstall = null
                        moduleInfo = null
                    }
                },
            ) {
                Column {
                    MapleInlineError(message = state.reason.takeIf { state.phase == RootModulePhase.FAILED })
                    DialogActions(
                        confirmText = stringResource(R.string.maple_module_install_confirm),
                        cancelText = stringResource(R.string.action_cancel),
                        confirmEnabled = state.phase != RootModulePhase.INSTALLING,
                        onCancel = {
                            pendingInstall?.delete()
                            pendingInstall = null
                        },
                        onConfirm = {
                            val file = pendingInstall ?: return@DialogActions
                            // 交给 Store 后由它接管文件并在安装结束后删除。
                            RootModuleStore.install(context, file)
                            haptics.click()
                            pendingInstall = null
                            retainedInstall = null
                            moduleInfo = null
                        },
                    )
                }
            }
            GlassDialog(
                show = showReboot,
                backdrop = backdrop,
                title = stringResource(R.string.maple_module_reboot_confirm_title),
                summary = stringResource(R.string.maple_module_reboot_confirm_summary),
                onDismissRequest = { if (!rebootRunning) showReboot = false },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.maple_module_reboot_confirm),
                    confirmEnabled = !rebootRunning,
                    onCancel = { showReboot = false },
                    onConfirm = {
                        showReboot = false
                        rebootRunning = true
                        scope.launch {
                            val failure = RootModuleStore.reboot(context)
                            rebootRunning = false
                            rebootError = failure?.let { context.getString(R.string.maple_module_reboot_failed, it) }
                        }
                    },
                )
            }
            val activeRemove = removeTarget ?: retainedRemove
            GlassDialog(
                show = removeTarget != null,
                backdrop = backdrop,
                title = stringResource(R.string.maple_module_remove_title),
                summary = activeRemove?.let { stringResource(R.string.maple_module_remove_summary, it.name) },
                onDismissRequest = { removeTarget = null },
                onDismissFinished = { if (removeTarget == null) retainedRemove = null },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.maple_module_remove_confirm),
                    destructive = true,
                    confirmEnabled = !state.busy,
                    onCancel = { removeTarget = null },
                    onConfirm = {
                        removeTarget?.let { RootModuleStore.remove(context, it.id) }
                        removeTarget = null
                    },
                )
            }
        },
    ) {
        moduleItems(
            root = root,
            state = state,
            inspectError = inspectError,
            rebootError = rebootError,
            onReboot = { showReboot = true },
            onRetry = { RootModuleStore.refresh(context, showProgress = true) },
            onRequestRoot = { RootAccess.request(context) },
            onToggle = { entry, enabled -> RootModuleStore.setEnabled(context, entry.id, enabled) },
            onRemove = { removeTarget = it },
            onShare = { entry ->
                shareBusyId = entry.id
                scope.launch {
                    shareError = RootModuleExporter.exportAndShare(context, entry.id)
                    shareBusyId = null
                }
            },
            shareBusyId = shareBusyId,
            shareError = shareError,
            onPickZip = {
                haptics.click()
                zipPicker.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"),
                )
            },
        )
    }
}

private fun LazyListScope.moduleItems(
    root: RootAccessState,
    state: RootModuleState,
    inspectError: String?,
    rebootError: String?,
    onReboot: () -> Unit,
    onRetry: () -> Unit,
    onRequestRoot: () -> Unit,
    onToggle: (RootModuleEntry, Boolean) -> Unit,
    onRemove: (RootModuleEntry) -> Unit,
    onShare: (RootModuleEntry) -> Unit,
    shareBusyId: String?,
    shareError: String?,
    onPickZip: () -> Unit,
) {
    item(key = "module_status_title") {
        SmallTitle(text = stringResource(R.string.maple_module_installed), modifier = mapleAnimateItem())
    }
    item(key = "module_status") {
        SettingsGroupCard(modifier = mapleAnimateItem()) {
            val manager = state.manager
            MapleArrowPreference(
                title = stringResource(R.string.maple_module_root_manager),
                summary = manager?.let { rootManagerDescription(it) }
                    ?: when {
                        state.phase == RootModulePhase.CHECKING -> stringResource(R.string.maple_system_root_manager_checking)
                        root.isGranted -> stringResource(R.string.maple_module_no_manager)
                        else -> stringResource(R.string.maple_system_reason_root_denied)
                    },
                icon = Icons.Rounded.Extension,
                enabled = !state.busy,
                onClick = onRetry,
            )
            if (!root.isGranted && !root.isChecking) {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_module_request_root),
                    summary = stringResource(R.string.maple_module_request_root_summary),
                    icon = Icons.Rounded.Extension,
                    onClick = onRequestRoot,
                )
            }
            MapleArrowPreference(
                title = stringResource(R.string.maple_module_install_zip),
                summary = stringResource(R.string.maple_module_install_zip_summary),
                icon = Icons.Rounded.FolderZip,
                enabled = state.canInstall,
                onClick = onPickZip,
            )
            if (state.modules.any { it.state == RootModule.ModuleState.PENDING_UPDATE || it.state == RootModule.ModuleState.PENDING_REMOVAL }) {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_module_reboot),
                    summary = stringResource(R.string.maple_module_reboot_summary),
                    icon = Icons.Rounded.RestartAlt,
                    enabled = !state.busy && !root.isChecking,
                    onClick = onReboot,
                )
            }
        }
    }
    if (inspectError != null) {
        item(key = "module_inspect_error") {
            MapleInlineError(message = inspectError)
        }
    }
    if (shareError != null) {
        item(key = "module_share_error") {
            MapleInlineError(message = shareError)
        }
    }
    if (rebootError != null) {
        item(key = "module_reboot_error") {
            MapleInlineError(message = rebootError)
        }
    }
    when {
        state.phase == RootModulePhase.CHECKING -> item(key = "module_loading") {
            MapleLoadingState(text = stringResource(R.string.maple_module_checking), modifier = mapleAnimateItem())
        }
        state.phase == RootModulePhase.FAILED && state.modules.isEmpty() -> item(key = "module_failed") {
            MapleErrorState(
                title = stringResource(R.string.maple_module_error_title),
                message = state.reason.ifBlank { stringResource(R.string.maple_module_error_summary) },
                onAction = onRetry,
                modifier = mapleAnimateItem(),
            )
        }
        else -> {
            if (state.reason.isNotBlank() && state.phase == RootModulePhase.FAILED) {
                item(key = "module_error") {
                    MapleInlineError(message = state.reason)
                }
            }
            if (state.modules.isEmpty()) {
                item(key = "module_empty") {
                    ListEmptyState(
                        title = stringResource(R.string.maple_module_empty_title),
                        summary = stringResource(R.string.maple_module_empty_summary),
                        icon = Icons.Rounded.Extension,
                        modifier = mapleAnimateItem(),
                    )
                }
            } else {
                item(key = "module_list_title") {
                    SmallTitle(
                        text = stringResource(R.string.maple_module_list_title, state.modules.size),
                        modifier = mapleAnimateItem(),
                    )
                }
                state.modules.forEachIndexed { position, entry ->
                    item(key = "module_${entry.id}") {
                        PreferenceGroupItem(
                            isFirst = position == 0,
                            isLast = position == state.modules.lastIndex,
                            modifier = mapleAnimateItem(),
                        ) {
                            ModuleRow(
                                entry = entry,
                                busy = state.busy,
                                acting = state.busyModuleId == entry.id,
                                shareBusy = shareBusyId == entry.id,
                                onToggle = { enabled -> onToggle(entry, enabled) },
                                onRemove = { onRemove(entry) },
                                onShare = { onShare(entry) },
                            )
                        }
                    }
                }
            }
            state.log.takeIf { it.isNotBlank() }?.let { log ->
                item(key = "module_log_title") {
                    SmallTitle(text = stringResource(R.string.maple_module_log), modifier = mapleAnimateItem())
                }
                item(key = "module_log") {
                    SettingsGroupCard(modifier = mapleAnimateItem()) {
                        Text(
                            text = log,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.fillMaxWidth().padding(MapleDimens.CardContentPadding),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleRow(
    entry: RootModuleEntry,
    busy: Boolean,
    acting: Boolean,
    shareBusy: Boolean,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onShare: () -> Unit,
) {
    val haptics = rememberMapleHaptics()
    val removable = entry.state == RootModule.ModuleState.ENABLED || entry.state == RootModule.ModuleState.DISABLED
    Column {
        BasicComponent(
            title = entry.name,
            summary = buildList {
                entry.description.takeIf { it.isNotBlank() }?.let(::add)
                entry.version.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.maple_module_version, it)) }
                entry.author.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.maple_module_author, it)) }
            }.joinToString(" · ").takeIf { it.isNotBlank() },
            startAction = { SettingsIcon(Icons.Rounded.Extension) },
            endActions = {
                if (acting) {
                    InfiniteProgressIndicator(
                        size = MapleDimens.ButtonIconSize,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.width(MapleDimens.IconEndPadding))
                }
                StatusText(
                    text = stringResource(entry.state.labelRes),
                    tone = when (entry.state) {
                        RootModule.ModuleState.ENABLED -> MapleTone.Positive
                        RootModule.ModuleState.DISABLED, RootModule.ModuleState.PENDING_REMOVAL -> MapleTone.Neutral
                        RootModule.ModuleState.PENDING_UPDATE -> MapleTone.Accent
                        RootModule.ModuleState.NONE -> MapleTone.Neutral
                    },
                )
                Switch(
                    checked = entry.enabled,
                    onCheckedChange = {
                        haptics.toggle(it)
                        onToggle(it)
                    },
                    enabled = !busy && removable,
                )
            },
        )
        if (entry.installed) {
            MapleActionRow(
                text = stringResource(R.string.maple_module_share),
                summary = stringResource(R.string.maple_module_share_summary),
                icon = Icons.Rounded.Share,
                enabled = !busy && !shareBusy,
                loading = shareBusy,
                onClick = onShare,
            )
        }
        if (removable) {
            MapleActionRow(
                text = stringResource(R.string.maple_module_remove),
                summary = stringResource(R.string.maple_module_remove_row_summary),
                icon = Icons.Rounded.Extension,
                destructive = true,
                enabled = !busy,
                onClick = onRemove,
            )
        }
    }
}

private val RootModule.ModuleState.labelRes: Int
    get() = when (this) {
        RootModule.ModuleState.NONE -> R.string.maple_module_state_none
        RootModule.ModuleState.ENABLED -> R.string.maple_module_state_enabled
        RootModule.ModuleState.DISABLED -> R.string.maple_module_state_disabled
        RootModule.ModuleState.PENDING_UPDATE -> R.string.maple_module_state_pending_update
        RootModule.ModuleState.PENDING_REMOVAL -> R.string.maple_module_state_pending_removal
    }

/** 把系统文件选择器返回的 URI 复制到应用缓存；失败返回 null。 */
private fun copyToCache(context: android.content.Context, uriValue: String): File? = runCatching {
    val uri = android.net.Uri.parse(uriValue)
    val directory = File(context.cacheDir, "root-modules").apply { mkdirs() }
    val target = File(directory, "module-${System.currentTimeMillis()}.zip")
    context.contentResolver.openInputStream(uri)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    } ?: return null
    target.takeIf { it.length() > 0L }
}.getOrNull()
