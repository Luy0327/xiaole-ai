package io.github.luy.xiaoleai.ui.screens.works

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.work.WorkExporter
import io.github.luy.xiaoleai.data.model.WorkFile
import io.github.luy.xiaoleai.data.model.WorkVersion
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.work.WorkPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

private const val SOURCE_DISPLAY_LIMIT = 200_000

/**
 * 作品详情：按版本试玩，看源码，恢复旧版，回到原对话。
 * 版本文本和历史直接来自作品库，旧版本内容不会改写。
 */
@Composable
internal fun WorkDetailScreen(
    workId: String,
    initialVersionId: String? = null,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenConversationWithDraft: (String, String) -> Unit = { _, _ -> },
) {
    val work by remember(workId) { WorkRepository.observeWork(workId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val versions by remember(workId) { WorkRepository.observeVersions(workId) }
        .collectAsStateWithLifecycle(initialValue = null)

    var selectedId by rememberSaveable(workId) { mutableStateOf(initialVersionId.orEmpty()) }
    var showSource by remember { mutableStateOf(false) }
    var restoreTarget by remember { mutableStateOf<WorkVersion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<WorkVersion?>(null) }
    var seedData by remember(workId) { mutableStateOf<Map<String, String>?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val exportDoneTemplate = stringResource(R.string.maple_work_export_done)
    val exportFailedTemplate = stringResource(R.string.maple_work_export_failed)
    val continueDraftTemplate = stringResource(R.string.maple_work_continue_draft)
    val restoreDoneTemplate = stringResource(R.string.maple_work_restore_done)
    val restoreFailedTemplate = stringResource(R.string.maple_work_restore_failed)
    LaunchedEffect(workId) {
        seedData = withContext(Dispatchers.IO) { WorkRepository.data(workId) }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val target = exportTarget
        exportTarget = null
        if (uri != null && target != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val bytes = WorkExporter.zip(target.files)
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("cannot open output document")
                    }
                }
                val message = result.fold(
                    onSuccess = { formatWorkMessage(exportDoneTemplate, target.version) },
                    onFailure = { error ->
                        formatWorkMessage(
                            exportFailedTemplate,
                            error.message ?: error.javaClass.simpleName,
                        )
                    },
                )
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val selected = versions?.let { list ->
        list.firstOrNull { it.id == selectedId }
            ?: list.firstOrNull { it.id == initialVersionId }
            ?: list.firstOrNull { it.id == work?.currentVersionId }
            ?: list.firstOrNull()
    }

    ScaffoldPage(
        title = work?.title ?: stringResource(R.string.maple_work_route_title),
        onBack = onBack,
    ) {
        when {
            versions == null -> item(key = "work_detail_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_work_loading))
            }
            work == null -> item(key = "work_detail_missing") {
                MapleErrorState(message = stringResource(R.string.maple_work_not_found))
            }
            selected == null -> item(key = "work_detail_missing_version") {
                MapleErrorState(message = stringResource(R.string.maple_work_version_missing))
            }
            else -> {
                val workItem = work!!
                item(key = "work_player") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillParentMaxHeight(0.55f)
                            .padding(horizontal = MapleDimens.PageHorizontal)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MiuixTheme.colorScheme.surface),
                    ) {
                        val seed = seedData
                        if (seed == null) {
                            MapleLoadingState(text = stringResource(R.string.maple_work_loading))
                        } else {
                            WorkPlayer(
                                workId = workId,
                                version = selected,
                                seedData = seed,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                settingsGroup(key = "work_actions") {
                    MapleArrowPreference(
                        title = stringResource(R.string.maple_work_source),
                        onClick = { showSource = true },
                    )
                    MapleArrowPreference(
                        title = stringResource(R.string.maple_work_export),
                        enabled = !busy,
                        onClick = {
                            exportTarget = selected
                            exportLauncher.launch(WorkExporter.defaultFileName(workItem.title, selected.version))
                        },
                    )
                    if (selected.id != workItem.currentVersionId) {
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_work_switch_latest),
                            onClick = { selectedId = workItem.currentVersionId.orEmpty() },
                        )
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_work_restore),
                            enabled = !busy,
                            onClick = { restoreTarget = selected },
                        )
                    }
                    workItem.conversationId?.let { conversationId ->
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_work_continue),
                            onClick = {
                                onOpenConversationWithDraft(
                                    conversationId,
                                    formatWorkMessage(
                                        continueDraftTemplate,
                                        workItem.title,
                                        selected.version,
                                    ),
                                )
                            },
                        )
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_work_open_conversation),
                            onClick = { onOpenConversation(conversationId) },
                        )
                    }
                }
                settingsGroup(key = "work_versions", titleRes = R.string.maple_work_versions_title) {
                    versions!!.forEach { version ->
                        val viewing = version.id == selected.id
                        MapleArrowPreference(
                            title = stringResource(R.string.maple_work_version_label, version.version) + if (viewing) {
                                " · " + stringResource(R.string.maple_work_version_viewing)
                            } else {
                                ""
                            },
                            summary = buildList {
                                if (version.title != workItem.title) add(version.title)
                                if (version.id == workItem.currentVersionId) {
                                    add(stringResource(R.string.maple_work_version_current))
                                }
                            }.joinToString(" · ").ifBlank { null },
                            onClick = { selectedId = version.id },
                        )
                    }
                }
            }
        }
    }

    if (showSource && selected != null) {
        val rendered = remember(selected) { renderSource(selected.files) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            largeScreen = true,
            title = stringResource(R.string.maple_work_source_title, selected.version),
            onDismissRequest = { showSource = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (rendered.truncated) {
                    Text(
                        text = stringResource(R.string.maple_work_source_truncated, SOURCE_DISPLAY_LIMIT),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                SelectionContainer {
                    Text(
                        text = rendered.text,
                        style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
            GlassDialogButton(
                onClick = { showSource = false },
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.maple_work_close),
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                )
            }
        }
    }

    val target = restoreTarget
    if (target != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_work_restore_confirm_title, target.version),
            summary = stringResource(R.string.maple_work_restore_confirm_body),
            onDismissRequest = { if (!busy) restoreTarget = null },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_work_restore),
                cancelText = stringResource(R.string.maple_work_close),
                confirmEnabled = !busy,
                onCancel = { if (!busy) restoreTarget = null },
                onConfirm = {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val result = runCatching { WorkRepository.restoreVersion(workId, target.id) }
                            busy = false
                            restoreTarget = null
                            result.onSuccess { restored ->
                                if (restored == null) {
                                    Toast.makeText(context, R.string.maple_work_not_found, Toast.LENGTH_SHORT).show()
                                } else {
                                    selectedId = restored.id
                                    Toast.makeText(
                                        context,
                                        formatWorkMessage(restoreDoneTemplate, restored.version),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }.onFailure { error ->
                                Toast.makeText(
                                    context,
                                    formatWorkMessage(
                                        restoreFailedTemplate,
                                        error.message ?: error.javaClass.simpleName,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                },
            )
        }
    }
}

private fun formatWorkMessage(template: String, vararg args: Any): String =
    String.format(Locale.getDefault(), template, *args)

private data class RenderedSource(val text: String, val truncated: Boolean)

private fun renderSource(files: List<WorkFile>): RenderedSource {
    val text = StringBuilder()
    var remaining = SOURCE_DISPLAY_LIMIT
    var truncated = false
    for (file in files) {
        text.append("// ").append(file.path).append('\n')
        if (remaining <= 0) {
            truncated = true
            break
        }
        if (file.content.length > remaining) {
            text.append(file.content, 0, remaining)
            remaining = 0
            truncated = true
        } else {
            text.append(file.content)
            remaining -= file.content.length
        }
        text.append("\n\n")
    }
    return RenderedSource(text.toString(), truncated)
}
