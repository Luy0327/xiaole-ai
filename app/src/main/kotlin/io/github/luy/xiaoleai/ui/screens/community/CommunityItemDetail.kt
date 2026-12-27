package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.root.RootModule
import io.github.luy.xiaoleai.data.library.CommunityArtifactTask
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityItemManifest
import io.github.luy.xiaoleai.data.library.CommunityLibraryStore
import io.github.luy.xiaoleai.data.library.CommunityMcpAdapter
import io.github.luy.xiaoleai.data.library.PromptDocument
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Switch
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 六类社区条目共用详情：公共来源、许可证、哈希和兼容性；类型专属动作交给调用方。
 *
 * 下载、校验与动作状态都由 App 级 Store 或调用方持有，关闭详情不会中断。
 */
@Composable
internal fun CommunityItemDetailDialog(
    item: CommunityItemManifest?,
    store: CommunityLibraryStore,
    onInstallSkillArchive: (File) -> Unit,
    onImportCharacter: (File) -> Unit,
    onAddMcpConfiguration: suspend (io.github.luy.xiaoleai.data.model.McpServerSetting) -> Unit,
    onInstallModule: (File) -> Unit = {},
    /** 插件扩展包安装：与 Skill 共用安装器，由调用方交给 AgentSkillsStore 并以 plugin 来源登记。 */
    onInstallPluginArchive: (File) -> Unit = {},
    onDismiss: () -> Unit,
) {
    if (item == null) return
    val kind = item.itemKind ?: return
    val scope = rememberCoroutineScope()
    val haptics = rememberMapleHaptics()
    val task = store.state.collectAsStateWithLifecycle().value.artifactTask?.takeIf {
        it.itemId == item.id && it.version == item.version
    }
    val completed = task as? CommunityArtifactTask.Succeeded
    val promptFailed = stringResource(R.string.community_center_prompt_apply_failed)
    val mcpFailed = stringResource(R.string.community_center_mcp_add_failed)
    val moduleInvalid = stringResource(R.string.community_center_module_zip_invalid)
    val resources = androidx.compose.ui.platform.LocalResources.current
    val moduleIdMismatch: (String, String) -> String = { expected, actual ->
        resources.getString(R.string.community_center_module_id_mismatch, expected, actual)
    }
    var promptPreview by remember(item.id, item.version) { mutableStateOf<String?>(null) }
    var promptApplied by remember(item.id, item.version) { mutableStateOf(false) }
    var actionRunning by remember(item.id, item.version) { mutableStateOf(false) }
    var actionError by remember(item.id, item.version) { mutableStateOf<String?>(null) }
    var permissionsStep by remember(item.id, item.version) { mutableStateOf(false) }
    var riskChecked by remember(item.id, item.version) { mutableStateOf(false) }
    val highRisk = kind == CommunityItemKind.Module

    LaunchedEffect(item.id, item.version) {
        // 重新打开条目时清掉上一次留下的成功/失败结果，避免直接落到“可安装”而无法重新校验；
        // 正在下载的任务保留，关闭再打开不会中断。
        val previous = store.state.value.artifactTask
        if (previous != null && previous !is CommunityArtifactTask.Running &&
            previous.itemId == item.id && previous.version == item.version
        ) {
            store.clearCommunityArtifactTask()
        }
    }
    LaunchedEffect(item.id, item.version, completed?.filePath) {
        if (kind != CommunityItemKind.SystemPrompt || completed == null) return@LaunchedEffect
        val source = withContext(Dispatchers.IO) {
            val cached = store.readCommunityArtifact(item)
            cached?.toString(Charsets.UTF_8)
                ?: runCatching { File(completed.filePath).readText() }.getOrNull()
        } ?: return@LaunchedEffect
        promptPreview = runCatching {
            if (source.trimStart().startsWith("---")) PromptDocument.parse(source).body else source.trim()
        }.getOrNull() ?: source
    }

    GlassDialog(
        show = true,
        backdrop = currentGlassOverlayBackdrop(),
        largeScreen = true,
        title = item.title,
        summary = item.summary,
        onDismissRequest = onDismiss,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = androidx.compose.ui.Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(R.string.community_center_item_version, item.version),
                style = MiuixTheme.textStyles.footnote1,
            )
            Text(
                text = stringResource(R.string.community_center_item_author, item.author.name),
                style = MiuixTheme.textStyles.footnote1,
            )
            Text(
                text = stringResource(R.string.community_center_item_license, item.license),
                style = MiuixTheme.textStyles.footnote1,
            )
            Text(
                text = stringResource(
                    R.string.community_center_item_source,
                    item.source.repository,
                    item.source.commit,
                ),
                style = MiuixTheme.textStyles.footnote1,
            )
            item.artifacts.forEach { artifact ->
                Text(
                    text = stringResource(R.string.community_center_item_sha256, artifact.sha256),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            item.minAppVersion?.let { minimum ->
                Text(
                    text = stringResource(R.string.community_center_item_compatibility, minimum),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            item.compatibility.androidMinSdk?.let { minimum ->
                Text(
                    text = stringResource(R.string.community_center_item_android_min_sdk, minimum),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            item.compatibility.agentApi?.let { api ->
                Text(
                    text = stringResource(R.string.community_center_item_agent_api, api),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            if (item.permissions.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.community_center_item_permissions, item.permissions.joinToString(" · ")),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            if (kind == CommunityItemKind.Mcp) {
                val transport = item.content.string("transport").orEmpty()
                val endpoint = item.content.string("url")
                    ?: item.content.string("command").orEmpty()
                Text(
                    text = stringResource(R.string.community_center_mcp_connection, transport, endpoint),
                    style = MiuixTheme.textStyles.footnote1,
                )
                Text(
                    text = stringResource(
                        R.string.community_center_mcp_tool_scope,
                        item.content["tool_scope"]?.jsonArray?.joinToString(" · ") { it.jsonPrimitive.contentOrNull.orEmpty() }.orEmpty(),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            if (kind == CommunityItemKind.Module) {
                Text(
                    text = stringResource(
                        R.string.community_center_module_metadata,
                        item.content.string("module_id").orEmpty(),
                        item.content.string("root_manager") ?: stringResource(R.string.community_center_module_any_manager),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
            promptPreview?.let { body ->
                Text(
                    text = body,
                    style = MiuixTheme.textStyles.body2,
                    modifier = androidx.compose.ui.Modifier.padding(top = MapleDimens.GroupSpacing),
                )
            }
            when (task) {
                is CommunityArtifactTask.Running -> MapleLoadingState(text = stringResource(R.string.community_center_download_running))
                is CommunityArtifactTask.Succeeded -> Text(
                    text = stringResource(R.string.community_center_downloaded),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                )
                is CommunityArtifactTask.Failed -> MapleInlineError(message = task.reason)
                null -> Unit
            }
            actionError?.let { MapleInlineError(message = it) }
            val permissionList = item.permissions.ifEmpty {
                listOf(stringResource(R.string.community_center_permission_none))
            }
            if (permissionsStep) {
                Text(
                    text = stringResource(
                        if (highRisk) R.string.community_center_high_risk_title else R.string.community_center_permission_title,
                        item.title,
                    ),
                    style = MiuixTheme.textStyles.headline1,
                    modifier = androidx.compose.ui.Modifier.padding(top = MapleDimens.GroupSpacing),
                )
                Text(
                    text = stringResource(
                        if (highRisk) R.string.community_center_high_risk_summary else R.string.community_center_permission_summary,
                        permissionList.joinToString("\n"),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = androidx.compose.ui.Modifier.padding(top = MapleDimens.IconEndPadding),
                )
                if (highRisk) {
                    BasicComponent(
                        title = stringResource(R.string.community_center_high_risk_ack),
                        onClick = { riskChecked = !riskChecked },
                        endActions = {
                            Switch(checked = riskChecked, onCheckedChange = { riskChecked = it })
                        },
                    )
                }
            }
            DialogActions(
                confirmText = when {
                    permissionsStep -> stringResource(
                        if (kind == CommunityItemKind.Module) {
                            R.string.community_center_install_module
                        } else {
                            R.string.community_center_install_plugin
                        },
                    )
                    else -> actionText(kind, completed != null, promptApplied)
                },
                cancelText = if (permissionsStep) {
                    stringResource(R.string.community_center_close)
                } else {
                    stringResource(R.string.community_center_close)
                },
                confirmEnabled = (task !is CommunityArtifactTask.Running && !actionRunning &&
                    (!promptApplied || completed == null)) && (!permissionsStep || !highRisk || riskChecked),
                onCancel = onDismiss,
                onConfirm = {
                    when {
                        permissionsStep -> {
                            val artifact = completed ?: return@DialogActions
                            if (kind == CommunityItemKind.Plugin) {
                                onInstallPluginArchive(File(artifact.filePath))
                                haptics.confirm()
                                onDismiss()
                            } else if (kind == CommunityItemKind.Module) {
                                val zip = File(artifact.filePath)
                                val packageInfo = RootModule.readPackage(zip)
                                val expectedId = item.content.string("module_id")
                                when {
                                    packageInfo == null -> actionError = moduleInvalid
                                    !expectedId.isNullOrBlank() && packageInfo.id != expectedId ->
                                        actionError = moduleIdMismatch(expectedId, packageInfo.id)
                                    else -> {
                                        onInstallModule(zip)
                                        haptics.confirm()
                                        onDismiss()
                                    }
                                }
                            }
                        }
                        completed == null -> store.downloadCommunityArtifact(item)
                        kind == CommunityItemKind.SystemPrompt -> {
                            val body = promptPreview?.trim().orEmpty()
                            if (body.isBlank()) {
                                actionError = promptFailed
                            } else {
                                actionRunning = true
                                actionError = null
                                scope.launch {
                                    val committed = store.applySystemPrompt(body)
                                    actionRunning = false
                                    promptApplied = committed
                                    if (committed) haptics.confirm() else actionError = promptFailed
                                }
                            }
                        }
                        kind == CommunityItemKind.Skill -> onInstallSkillArchive(File(completed.filePath)).also { onDismiss() }
                        kind == CommunityItemKind.Character -> onImportCharacter(File(completed.filePath)).also { onDismiss() }
                        kind == CommunityItemKind.Mcp -> {
                            actionRunning = true
                            actionError = null
                            scope.launch {
                                try {
                                    onAddMcpConfiguration(CommunityMcpAdapter.toPendingServer(item))
                                    haptics.confirm()
                                    onDismiss()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Throwable) {
                                    actionError = failure.message?.takeIf(String::isNotBlank) ?: mcpFailed
                                } finally {
                                    actionRunning = false
                                }
                            }
                        }
                        kind == CommunityItemKind.Plugin || kind == CommunityItemKind.Module -> {
                            // 权限说明作为详情内的下一步呈现，不再叠一层遮罩。
                            permissionsStep = true
                        }
                    }
                },
            )
        }
    }

}

@Composable
private fun actionText(kind: CommunityItemKind, downloaded: Boolean, promptApplied: Boolean): String = when {
    promptApplied -> stringResource(R.string.community_center_prompt_applied)
    !downloaded -> stringResource(R.string.community_center_download)
    kind == CommunityItemKind.SystemPrompt -> stringResource(R.string.community_center_apply_prompt)
    kind == CommunityItemKind.Skill -> stringResource(R.string.community_center_install_skill)
    kind == CommunityItemKind.Character -> stringResource(R.string.community_center_import_character)
    kind == CommunityItemKind.Mcp -> stringResource(R.string.community_center_add_mcp_config)
    kind == CommunityItemKind.Plugin -> stringResource(R.string.community_center_install_plugin)
    kind == CommunityItemKind.Module -> stringResource(R.string.community_center_install_module)
    else -> stringResource(R.string.community_center_download)
}

private fun kotlinx.serialization.json.JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
