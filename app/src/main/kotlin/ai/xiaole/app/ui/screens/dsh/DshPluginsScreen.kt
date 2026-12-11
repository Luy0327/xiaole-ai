package ai.xiaole.app.ui.screens.dsh

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.design.LumenEmptyCard
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.DshHostStatus
import ai.xiaole.app.ui.model.DshPluginItemUi
import ai.xiaole.app.ui.model.displayText
import ai.xiaole.app.ui.model.pluginType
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

/**
 * DSH 插件管理界面。
 *
 * 本阶段仅实现 UI 框架，Runtime 调用部分标注 TODO。
 * 遵循琉光 Lumen Glass v2 设计系统，使用现有组件（ScaffoldPage、Card、GlassDialog 等）。
 */
@Composable
fun DshPluginsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    // UI 状态（简化版，不使用 ViewModel）
    var hostStatus by remember { mutableStateOf<DshHostStatus>(DshHostStatus.Unknown) }
    var currentProfile by remember { mutableStateOf("web") }
    var plugins by remember { mutableStateOf<List<DshPluginItemUi>>(emptyList()) }
    var isLoadingHost by remember { mutableStateOf(false) }
    var isLoadingPlugins by remember { mutableStateOf(false) }
    var busyPluginPackage by remember { mutableStateOf<String?>(null) }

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

    val operationPending = isLoadingHost || isLoadingPlugins || busyPluginPackage != null

    // TODO: 初始化时加载 Host 状态和插件列表
    // LaunchedEffect(Unit) {
    //     val factory = DshPluginRuntimeFactory(context)
    //     hostStatus = when (val result = factory.ensureHost()) {
    //         is DshHostEnsureResult.AlreadyReady -> DshHostStatus.Ready(...)
    //         is DshHostEnsureResult.EnvironmentNotReady -> DshHostStatus.EnvironmentNotReady(result.message)
    //         else -> DshHostStatus.NotReady
    //     }
    //     if (hostStatus is DshHostStatus.Ready) {
    //         val runtime = DshPluginRuntime(context)
    //         plugins = runtime.getInstalledPlugins(currentProfile).map { ... }
    //     }
    // }

    val onPrepareHost: () -> Unit = {
        if (!isLoadingHost) {
            scope.launch {
                isLoadingHost = true
                // TODO: 调用 DshPluginRuntimeFactory(context).ensureHost()
                // 根据结果更新 hostStatus
                isLoadingHost = false
                errorMessage = "DSH Runtime not implemented yet"
            }
        }
    }

    val onTogglePlugin: (DshPluginItemUi, Boolean) -> Unit = { plugin, enabled ->
        if (!operationPending) {
            scope.launch {
                busyPluginPackage = plugin.packageName
                // TODO: 调用 runtime.setEnabled(currentProfile, plugin.packageName, enabled)
                // 成功后更新 plugins 列表
                busyPluginPackage = null
                errorMessage = "DSH Runtime not implemented yet"
            }
        }
    }

    val onUninstallPlugin: (DshPluginItemUi) -> Unit = { plugin ->
        if (!operationPending) {
            scope.launch {
                busyPluginPackage = plugin.packageName
                // TODO: 调用 runtime.remove(currentProfile, plugin.packageName)
                // 成功后从 plugins 列表移除
                busyPluginPackage = null
                uninstallTarget = null
                errorMessage = "DSH Runtime not implemented yet"
            }
        }
    }

    val onInstallPlugin: () -> Unit = {
        // TODO: 显示安装 Dialog/Sheet，支持 npm/GitHub/Git/本地来源
        errorMessage = "Plugin installation UI not implemented yet. Future: show install dialog with source type selector."
    }

    ScaffoldPage(
        title = stringResource(R.string.route_dsh_plugins),
        onBack = onBack,
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()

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
                        append("${stringResource(R.string.dsh_plugin_detail_source)}: ${plugin.source.displayText}\n")
                        if (plugin.description.isNotBlank()) {
                            append("${stringResource(R.string.dsh_plugin_detail_description)}: ${plugin.description}\n")
                        }
                        append("${stringResource(R.string.dsh_plugin_detail_bundle)}: ${if (plugin.hasBundle) "✓" else "✗"}\n")
                        append("${stringResource(R.string.dsh_plugin_detail_client)}: ${if (plugin.hasClient) "✓" else "✗"}")
                        if (plugin.hasClient) {
                            append("\n${stringResource(R.string.dsh_plugin_detail_client_note)}")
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
                            summary = "${status.profile} · ${status.stage} · ${status.error}",
                        )
                    }
                }
            }
        }

        // Profile 选择器
        // TODO: 实现 GlassDropdownPreference 切换 profile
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
                    summary = "Profile switching UI not implemented yet",
                )
            }
        }

        // 安装插件入口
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

        // DSH 运行时控制（TODO）
        // TODO: 实现 DSH 启动/停止/日志查看功能
        // item(key = "process_title") { SmallTitle(stringResource(R.string.dsh_process_title)) }
        // item(key = "process") { ... }
    }
}
