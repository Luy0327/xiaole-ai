package io.github.luy.xiaoleai.ui.screens.community

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.CommunityArtifactTask
import io.github.luy.xiaoleai.data.library.CommunityCenterProjection
import io.github.luy.xiaoleai.data.library.CommunityItemKind
import io.github.luy.xiaoleai.data.library.CommunityLibraryStore
import io.github.luy.xiaoleai.data.library.CommunityMcpAdapter
import io.github.luy.xiaoleai.data.library.LibraryLoad
import io.github.luy.xiaoleai.data.library.PromptDocument
import io.github.luy.xiaoleai.data.library.isBusy
import io.github.luy.xiaoleai.data.library.valueOrNull
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.ui.components.ChoiceChip
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleTone
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.StatusText
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.screens.library.rememberCommunityLibraryStore
import io.github.luy.xiaoleai.ui.components.MapleIcons
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

@Composable
internal fun CommunityCenterScreen(
    initialKind: String,
    onInstallSkillArchive: (File) -> Unit,
    onImportCharacter: (File) -> Unit,
    onAddMcpConfiguration: suspend (McpServerSetting) -> Unit,
    onBack: () -> Unit,
) {
    val store = rememberCommunityLibraryStore()
    val state by store.state.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptics = rememberMapleHaptics()
    val catalog = state.catalog
    val initialSelection = CommunityItemKind.fromWire(initialKind) ?: CommunityItemKind.SystemPrompt
    var selectedKind by rememberSaveable { mutableStateOf(initialSelection.wireValue) }
    var selectedItem by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = CommunityItemKind.fromWire(selectedKind) ?: CommunityItemKind.SystemPrompt
    val index = catalog.valueOrNull
    val items = index?.let { CommunityCenterProjection.itemsFor(it, kind) }.orEmpty()
    val detail = items.firstOrNull { "${it.kind}/${it.id}" == selectedItem }
    val promptApplyFailedText = stringResource(R.string.community_center_prompt_apply_failed)
    var promptPreview by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var promptApplyRunning by androidx.compose.runtime.remember { mutableStateOf(false) }
    var promptApplied by androidx.compose.runtime.remember { mutableStateOf(false) }
    var promptApplyError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var mcpImportRunning by androidx.compose.runtime.remember { mutableStateOf(false) }
    var mcpImportError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    val mcpImportFailedText = stringResource(R.string.community_center_mcp_add_failed)

    LaunchedEffect(store) {
        store.refreshCommunityCatalog(force = false)
    }

    val artifactTask = state.artifactTask
    LaunchedEffect(detail?.id, detail?.version, artifactTask) {
        promptPreview = null
        promptApplyRunning = false
        promptApplied = false
        promptApplyError = null
        mcpImportRunning = false
        mcpImportError = null
        val selected = detail ?: return@LaunchedEffect
        val completed = artifactTask as? CommunityArtifactTask.Succeeded ?: return@LaunchedEffect
        if (selected.itemKind != CommunityItemKind.SystemPrompt ||
            completed.itemId != selected.id || completed.version != selected.version
        ) return@LaunchedEffect
        val bytes = withContext(Dispatchers.IO) { store.readCommunityArtifact(selected) } ?: return@LaunchedEffect
        val source = bytes.toString(Charsets.UTF_8)
        promptPreview = runCatching {
            if (source.trimStart().startsWith("---")) PromptDocument.parse(source).body else source.trim()
        }.getOrNull() ?: source
    }

    ScaffoldPage(
        title = stringResource(R.string.community_center_title),
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MapleIcons.Refresh,
                contentDescription = stringResource(R.string.community_center_refresh),
                enabled = state.catalogConfigured && !catalog.isBusy(),
                onClick = { store.refreshCommunityCatalog() },
            )
        },
        overlay = {
            if (detail != null) {
                val task = state.artifactTask?.takeIf {
                    it.itemId == detail.id && it.version == detail.version
                }
                val completed = task as? CommunityArtifactTask.Succeeded
                val actionText = when {
                    promptApplied -> stringResource(R.string.community_center_prompt_applied)
                    completed != null && kind == CommunityItemKind.SystemPrompt ->
                        stringResource(R.string.community_center_apply_prompt)
                    completed != null && kind == CommunityItemKind.Skill ->
                        stringResource(R.string.community_center_install_skill)
                    completed != null && kind == CommunityItemKind.Character ->
                        stringResource(R.string.community_center_import_character)
                    completed != null && kind == CommunityItemKind.Mcp ->
                        stringResource(R.string.community_center_add_mcp_config)
                    else -> stringResource(R.string.community_center_download)
                }
                GlassDialog(
                    show = true,
                    backdrop = currentGlassOverlayBackdrop(),
                    largeScreen = true,
                    title = detail.title,
                    summary = detail.summary,
                    onDismissRequest = { selectedItem = null },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.community_center_item_version, detail.version),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        Text(
                            text = stringResource(R.string.community_center_item_author, detail.author.name),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        Text(
                            text = stringResource(R.string.community_center_item_license, detail.license),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        Text(
                            text = stringResource(
                                R.string.community_center_item_source,
                                detail.source.repository,
                                detail.source.commit,
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        detail.artifacts.forEach { artifact ->
                            Text(
                                text = stringResource(R.string.community_center_item_sha256, artifact.sha256),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        detail.minAppVersion?.let { minimum ->
                            Text(
                                text = stringResource(R.string.community_center_item_compatibility, minimum),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        detail.compatibility.androidMinSdk?.let { minimum ->
                            Text(
                                text = stringResource(R.string.community_center_item_android_min_sdk, minimum),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        detail.compatibility.agentApi?.let { api ->
                            Text(
                                text = stringResource(R.string.community_center_item_agent_api, api),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        if (kind == CommunityItemKind.Mcp) {
                            val endpoint = detail.content["url"]?.jsonPrimitive?.contentOrNull
                                ?: detail.content["command"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val toolScope = detail.content["tool_scope"]?.jsonArray
                                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                                .orEmpty()
                            Text(
                                text = stringResource(
                                    R.string.community_center_mcp_connection,
                                    detail.content["transport"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    endpoint,
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                            Text(
                                text = stringResource(
                                    R.string.community_center_mcp_tool_scope,
                                    toolScope.joinToString(),
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        if (detail.permissions.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.community_center_item_permissions,
                                    detail.permissions.joinToString(),
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        if (promptPreview != null && kind == CommunityItemKind.SystemPrompt) {
                            Text(
                                text = promptPreview.orEmpty().take(1200),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 12,
                            )
                        }
                        MapleInlineError(message = promptApplyError)
                        MapleInlineError(message = mcpImportError)
                        if (mcpImportRunning) {
                            MapleLoadingState(text = stringResource(R.string.community_center_mcp_adding))
                        }
                        when (task) {
                            is CommunityArtifactTask.Running -> MapleLoadingState(
                                text = stringResource(R.string.community_center_download_running),
                            )
                            is CommunityArtifactTask.Succeeded -> Text(
                                text = stringResource(R.string.community_center_downloaded),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            is CommunityArtifactTask.Failed -> MapleInlineError(message = task.reason)
                            null -> Unit
                        }
                    }
                    DialogActions(
                        confirmText = actionText,
                        cancelText = stringResource(R.string.community_center_close),
                        confirmEnabled = state.catalogConfigured && task !is CommunityArtifactTask.Running &&
                            !promptApplyRunning && !mcpImportRunning &&
                            (!promptApplied || task !is CommunityArtifactTask.Succeeded),
                        onCancel = { selectedItem = null },
                        onConfirm = {
                            when {
                                completed != null && kind == CommunityItemKind.SystemPrompt -> {
                                    val body = promptPreview?.trim().orEmpty()
                                    if (body.isBlank()) {
                                        promptApplyError = promptApplyFailedText
                                    } else {
                                        promptApplyRunning = true
                                        promptApplyError = null
                                        scope.launch {
                                            val committed = store.applySystemPrompt(body)
                                            promptApplyRunning = false
                                            promptApplied = committed
                                            if (committed) haptics.confirm()
                                            else promptApplyError = promptApplyFailedText
                                        }
                                    }
                                }
                                completed != null && kind == CommunityItemKind.Skill -> {
                                    onInstallSkillArchive(File(completed.filePath))
                                    selectedItem = null
                                }
                                completed != null && kind == CommunityItemKind.Character -> {
                                    onImportCharacter(File(completed.filePath))
                                    selectedItem = null
                                }
                                completed != null && kind == CommunityItemKind.Mcp -> {
                                    mcpImportRunning = true
                                    mcpImportError = null
                                    scope.launch {
                                        try {
                                            onAddMcpConfiguration(CommunityMcpAdapter.toPendingServer(detail))
                                            haptics.confirm()
                                            selectedItem = null
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Throwable) {
                                            mcpImportError = failure.message?.takeIf(String::isNotBlank)
                                                ?: mcpImportFailedText
                                        } finally {
                                            mcpImportRunning = false
                                        }
                                    }
                                }
                                else -> store.downloadCommunityArtifact(detail)
                            }
                        },
                    )
                }
            }
        },
    ) {
        item(key = "community_center_categories") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = MapleDimens.PageHorizontal)
                    .padding(bottom = MapleDimens.GroupSpacing),
                horizontalArrangement = Arrangement.spacedBy(MapleDimens.IconEndPadding),
            ) {
                CommunityItemKind.entries.forEach { option ->
                    ChoiceChip(
                        text = stringResource(option.labelRes),
                        selected = option == kind,
                        onClick = { selectedKind = option.wireValue },
                    )
                }
            }
        }
        when {
            !state.catalogConfigured -> item(key = "community_center_not_configured") {
                ListEmptyState(
                    title = stringResource(R.string.community_center_not_configured_title),
                    summary = stringResource(R.string.community_center_not_configured_summary),
                    icon = MapleIcons.GridView,
                    modifier = mapleAnimateItem(),
                )
            }
            catalog is LibraryLoad.Loading -> item(key = "community_center_loading") {
                MapleLoadingState(
                    text = stringResource(R.string.community_center_loading),
                    modifier = mapleAnimateItem(),
                )
            }
            catalog is LibraryLoad.Failed -> item(key = "community_center_failed") {
                MapleErrorState(
                    title = stringResource(R.string.community_center_error_title),
                    message = catalog.reason,
                    onAction = { store.refreshCommunityCatalog() },
                    modifier = mapleAnimateItem(),
                )
            }
            else -> {
                (catalog as? LibraryLoad.Ready)?.error?.let { error ->
                    item(key = "community_center_refresh_error") {
                        MapleErrorState(
                            message = error,
                            onAction = { store.refreshCommunityCatalog() },
                            modifier = mapleAnimateItem(),
                        )
                    }
                }
                if (catalog.isBusy()) {
                    item(key = "community_center_refreshing") {
                        MapleLoadingState(
                            text = stringResource(R.string.community_center_loading),
                            modifier = mapleAnimateItem(),
                        )
                    }
                }
                if (items.isEmpty()) {
                    item(key = "community_center_empty") {
                        ListEmptyState(
                            title = stringResource(R.string.community_center_empty_title),
                            summary = stringResource(R.string.community_center_empty_summary),
                            icon = MapleIcons.GridView,
                            modifier = mapleAnimateItem(),
                        )
                    }
                } else {
                    item(key = "community_center_count") {
                        SmallTitle(
                            text = items.size.toString(),
                            modifier = mapleAnimateItem(Modifier.padding(horizontal = MapleDimens.PageHorizontal)),
                        )
                    }
                    itemsIndexed(items, key = { _, item -> "community_${item.kind}_${item.id}" }) { position, item ->
                        PreferenceGroupItem(
                            isFirst = position == 0,
                            isLast = position == items.lastIndex,
                            modifier = mapleAnimateItem(),
                        ) {
                            MapleArrowPreference(
                                title = item.title,
                                summary = item.summary,
                                onClick = { selectedItem = "${item.kind}/${item.id}" },
                                endActions = {
                                    val task = state.artifactTask
                                    val downloaded = task is CommunityArtifactTask.Succeeded &&
                                        task.itemId == item.id && task.version == item.version
                                    StatusText(
                                        text = if (downloaded) {
                                            stringResource(R.string.community_center_downloaded)
                                        } else {
                                            stringResource(R.string.community_center_item_version, item.version)
                                        },
                                        tone = if (downloaded) MapleTone.Positive else MapleTone.Neutral,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private val CommunityItemKind.labelRes: Int
    get() = when (this) {
        CommunityItemKind.SystemPrompt -> R.string.community_center_kind_system_prompt
        CommunityItemKind.Skill -> R.string.community_center_kind_skill
        CommunityItemKind.Mcp -> R.string.community_center_kind_mcp
        CommunityItemKind.Character -> R.string.community_center_kind_character
        CommunityItemKind.Plugin -> R.string.community_center_kind_plugin
    }
