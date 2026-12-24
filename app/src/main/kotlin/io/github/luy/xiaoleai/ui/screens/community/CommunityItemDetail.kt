package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import io.github.luy.xiaoleai.data.library.CommunityArtifactTask
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityItemManifest
import io.github.luy.xiaoleai.data.library.CommunityLibraryStore
import io.github.luy.xiaoleai.data.library.CommunityMcpAdapter
import io.github.luy.xiaoleai.data.library.PromptDocument
import io.github.luy.xiaoleai.ui.components.DialogActions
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
 * 五类社区条目共用详情：公共来源、许可证、哈希和兼容性；类型专属动作交给调用方。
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
    onInstallPlugin: (CommunityItemManifest, File) -> Unit,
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
    var promptPreview by remember(item.id, item.version) { mutableStateOf<String?>(null) }
    var promptApplied by remember(item.id, item.version) { mutableStateOf(false) }
    var actionRunning by remember(item.id, item.version) { mutableStateOf(false) }
    var actionError by remember(item.id, item.version) { mutableStateOf<String?>(null) }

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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            if (kind == CommunityItemKind.Plugin) {
                Text(
                    text = stringResource(
                        R.string.community_center_plugin_metadata,
                        item.packageName.orEmpty(),
                        item.apkVersionName.orEmpty(),
                        item.hostApi.orEmpty(),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                )
                if (item.androidPermissions.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.community_center_plugin_permissions,
                            item.androidPermissions.joinToString(" · "),
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                    )
                }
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
            DialogActions(
                confirmText = actionText(kind, completed != null, promptApplied),
                cancelText = stringResource(R.string.community_center_close),
                confirmEnabled = task !is CommunityArtifactTask.Running && !actionRunning &&
                    (!promptApplied || completed == null),
                onCancel = onDismiss,
                onConfirm = {
                    when {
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
                        kind == CommunityItemKind.Plugin -> {
                            onInstallPlugin(item, File(completed.filePath))
                            onDismiss()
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
    else -> stringResource(R.string.community_center_download)
}

private fun kotlinx.serialization.json.JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
