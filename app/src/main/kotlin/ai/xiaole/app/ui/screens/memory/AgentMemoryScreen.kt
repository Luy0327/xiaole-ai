package ai.xiaole.app.ui.screens.memory

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.xiaole.app.R
import ai.xiaole.app.ui.design.LumenDialogActions
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.components.TopBarActionButton
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.layout.horizontalCutoutPadding
import ai.xiaole.app.ui.markdown.LazyStaticMarkdown
import ai.xiaole.app.ui.markdown.MarkdownTone
import ai.xiaole.app.ui.model.AgentMemoryAction
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.MemoryScopeUi
import ai.xiaole.app.ui.design.LumenChip
import java.text.NumberFormat
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Delete
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class MemoryViewMode { Preview, Edit }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AgentMemoryScreen(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
    onOpenAllFacts: () -> Unit = {},
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var sourceToForget by remember { mutableStateOf<String?>(null) }
    var forgetAdapter by remember { mutableStateOf(false) }
    var sourceToEnable by remember { mutableStateOf<String?>(null) }
    var retainedNotice by remember { mutableStateOf(state.notice) }
    if (state.notice != null) retainedNotice = state.notice
    var mode by rememberSaveable {
        mutableStateOf(
            if (!state.isLoading && state.savedContent.isBlank()) MemoryViewMode.Edit else MemoryViewMode.Preview,
        )
    }
    var initialModeResolved by rememberSaveable { mutableStateOf(!state.isLoading) }
    LaunchedEffect(state.isLoading) {
        if (!state.isLoading && !initialModeResolved) {
            initialModeResolved = true
            mode = if (state.savedContent.isBlank()) MemoryViewMode.Edit else MemoryViewMode.Preview
        }
    }
    val currentMode = mode
    val imeVisible = WindowInsets.isImeVisible
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { onAction(AgentMemoryAction.ExportTo(it.toString())) } }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onAction(AgentMemoryAction.ImportFrom(it.toString())) } }
    val auditExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { onAction(AgentMemoryAction.ExportAuditTo(it.toString())) } }
    val canClear = !state.readOnly && !state.isLoading && !state.isSaving && state.draft.isNotEmpty()

    PageScaffold(
        title = stringResource(R.string.ui_memory_b55ff5),
        onBack = { onAction(AgentMemoryAction.NavigateBack) },
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Glass.Delete,
                contentDescription = stringResource(R.string.ui_clear_all_memory_a43bd3),
                enabled = canClear,
                onClick = { showClearDialog = true },
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()
            GlassDialog(
                show = sourceToEnable != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.memory_external_title),
                summary = stringResource(R.string.memory_external_consent),
                onDismissRequest = { sourceToEnable = null },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.memory_external_enable),
                    onCancel = { sourceToEnable = null },
                    onConfirm = {
                        sourceToEnable?.let { onAction(AgentMemoryAction.ConfigureExternalSource(it, enabled = true)) }
                        sourceToEnable = null
                    },
                )
            }
            GlassDialog(
                show = sourceToForget != null || forgetAdapter,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.memory_external_forget),
                summary = stringResource(if (forgetAdapter) R.string.memory_external_forget_all_summary else R.string.memory_external_forget_summary),
                onDismissRequest = { sourceToForget = null; forgetAdapter = false },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.memory_external_forget),
                    destructive = true,
                    onCancel = { sourceToForget = null; forgetAdapter = false },
                    onConfirm = {
                        if (forgetAdapter) onAction(AgentMemoryAction.ForgetExternalAdapter)
                        else sourceToForget?.let { onAction(AgentMemoryAction.ForgetExternalSource(it)) }
                        sourceToForget = null
                        forgetAdapter = false
                    },
                )
            }
            GlassDialog(
                show = showClearDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.ui_clear_all_memory_a43bd3),
                summary = stringResource(R.string.ui_the_entire_contents_of_memory_md_will_be_deleted_and_83a8ac),
                onDismissRequest = { showClearDialog = false },
            ) {
                LumenDialogActions(
                    confirmText = stringResource(R.string.memory_clear),
                    destructive = true,
                    confirmEnabled = !state.isSaving,
                    onCancel = { showClearDialog = false },
                    onConfirm = {
                        showClearDialog = false
                        onAction(AgentMemoryAction.Clear)
                    },
                )
            }

            val activeNotice = state.notice ?: retainedNotice
            GlassDialog(
                show = state.notice != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.ui_memory_b55ff5),
                summary = activeNotice,
                onDismissRequest = { onAction(AgentMemoryAction.DismissNotice) },
                onDismissFinished = { if (state.notice == null) retainedNotice = null },
            ) {
                GlassDialogButton(
                    onClick = { onAction(AgentMemoryAction.DismissNotice) },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.ui_knew_cb63c6),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        },
    ) { paddingValues, scrollBehavior, sidePadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = sidePadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            MemoryScopeSelector(
                state = state,
                onSelect = { onAction(AgentMemoryAction.SelectScope(it)) },
            )
            if (!state.readOnly) {
                AnimatedVisibility(
                    visible = !imeVisible,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    MemorySettingsGroup(state = state, onAction = onAction)
                }
            }
            if (state.scope.isAssistant && !imeVisible && state.externalMemoryGroups.isNotEmpty()) {
                ExternalMemorySourcesCard(
                    state, onAction,
                    onEnable = { sourceToEnable = it },
                    onForget = { sourceToForget = it },
                    onForgetAll = { forgetAdapter = true },
                )
            }
            if (state.scope.isAssistant) {
                MemoryProposalCard(state = state, onAction = onAction)
                MemoryAuditCard(
                    state = state,
                    onExport = { auditExportLauncher.launch("xiaole-memory-audit.json") },
                    onClear = { onAction(AgentMemoryAction.ClearAudit) },
                )
            }
            // 工作台含分层召回开关、领域授权、纠正与遗忘等写操作；角色现实记忆只读，整卡不显示。
            if (!state.readOnly) {
                MemoryWorkbenchCard(
                    state = state,
                    onAction = onAction,
                    onForgetSource = { sourceId ->
                        sourceToForget = sourceId
                        forgetAdapter = false
                    },
                )
            }
            if (state.scope.isAssistant) {
                StructuredMemorySummaryCard(
                    state = state,
                    onSummarize = { onAction(AgentMemoryAction.Summarize) },
                    onForget = { atomId, revision -> onAction(AgentMemoryAction.ForgetStructuredFact(atomId, revision)) },
                    onAction = onAction,
                    onExport = { exportLauncher.launch("xiaole-memory.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                    onOpenAllFacts = onOpenAllFacts,
                )
            } else {
                CharacterMemoryFactsCard(state)
            }
            if (!state.readOnly) {
                MemoryDocumentCard(
                    state = state,
                    mode = currentMode,
                    onModeChange = { mode = it },
                    onDraftChange = { onAction(AgentMemoryAction.DraftChanged(it)) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                )
                MemorySaveBar(
                    state = state,
                    onDiscard = { onAction(AgentMemoryAction.DraftChanged(state.savedContent)) },
                    onSave = { onAction(AgentMemoryAction.Save) },
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CharacterMemoryFactsCard(state: AgentMemoryUiState) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.ui_structured_memory_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
            )
            if (state.structuredFactItems.isEmpty()) {
                Text(
                    text = stringResource(R.string.ui_structured_memory_empty),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.structuredFactItems.take(8).forEach { fact ->
                    Text(
                        text = "• ${fact.text}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryScopeSelector(
    state: AgentMemoryUiState,
    onSelect: (MemoryScopeUi) -> Unit,
) {
    val assistantLabel = stringResource(R.string.memory_scope_assistant)
    val roleScope = state.availableRoleScope
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LumenChip(
                text = assistantLabel,
                selected = state.scope.isAssistant,
                onClick = { onSelect(MemoryScopeUi.Assistant) },
            )
            LumenChip(
                text = roleScope?.characterName ?: stringResource(R.string.memory_scope_character),
                selected = state.scope.isReadOnly,
                enabled = roleScope != null,
                onClick = { roleScope?.let(onSelect) },
            )
        }
        Text(
            text = stringResource(
                if (state.scope.isReadOnly) R.string.memory_scope_character_read_only
                else if (roleScope == null) R.string.memory_scope_role_unavailable
                else R.string.memory_scope_assistant_editable,
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ExternalMemorySourcesCard(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
    onEnable: (String) -> Unit,
    onForget: (String) -> Unit,
    onForgetAll: () -> Unit,
) {
    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState())) {
            BasicComponent(title = stringResource(R.string.memory_external_title))
            val editable = !state.isLoading && !state.externalMemoryBusy
            for (group in state.externalMemoryGroups) {
                val label = stringResource(when (group.type) {
                    "xiaobu_order" -> R.string.memory_external_orders
                    "xiaobu_place" -> R.string.memory_external_places
                    else -> R.string.memory_external_records
                })
                val status = when {
                    group.errorCode == "ROOT_REQUIRED" -> stringResource(R.string.memory_external_root_required)
                    group.errorCode == "MEMORY_MODEL_UNAVAILABLE" -> stringResource(R.string.memory_external_model_unavailable)
                    group.errorCode != null -> stringResource(R.string.memory_external_error)
                    group.lastSyncAt != null -> java.text.DateFormat.getDateTimeInstance().format(java.util.Date(group.lastSyncAt))
                    else -> null
                }
                SwitchPreference(title = label, summary = status, checked = group.enabled, enabled = editable,
                    onCheckedChange = { enabled ->
                        if (enabled) onEnable(group.type)
                        else onAction(AgentMemoryAction.ConfigureExternalSource(group.type, enabled = false))
                    })
                if (group.enabled) {
                    SwitchPreference(
                        title = stringResource(R.string.memory_external_auto_accept, label),
                        checked = group.autoAccept,
                        enabled = editable,
                        onCheckedChange = { onAction(AgentMemoryAction.ConfigureExternalSource(group.type, autoAccept = it)) },
                    )
                }
                for (source in group.sources) {
                    BasicComponent(
                        title = source.text.take(100),
                        summary = source.occurredAt?.let { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it)) }
                            ?: stringResource(R.string.memory_external_unknown_time),
                        endActions = {
                            TextButton(text = stringResource(R.string.memory_external_forget), enabled = editable,
                                onClick = { onForget(source.id) })
                        },
                    )
                }
            }
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = stringResource(R.string.memory_external_sync),
                    enabled = editable && state.enabled && state.externalMemoryGroups.any { it.enabled },
                    onClick = { onAction(AgentMemoryAction.SyncExternalSources) })
                TextButton(text = stringResource(R.string.memory_external_forget_all), enabled = editable,
                    onClick = onForgetAll)
            }
        }
    }
}

@Composable
private fun MemorySettingsGroup(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        SwitchPreference(
            title = stringResource(R.string.ui_enable_memory_4b69b7),
            summary = stringResource(R.string.ui_after_closing_no_memory_will_be_injected_and_the_mod_db3d23),
            checked = state.enabled,
            enabled = !state.isLoading,
            onCheckedChange = { onAction(AgentMemoryAction.ToggleEnabled(it)) },
        )
        BasicComponent(
            title = stringResource(R.string.ui_core_memory_injection_budget_48b5d5),
            summary = stringResource(R.string.memory_budget_summary, formatNumber(state.coreBudgetChars)),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryWorkbenchCard(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
    onForgetSource: (String) -> Unit,
) {
    var searchText by rememberSaveable { mutableStateOf("") }
    var selectedLayer by rememberSaveable { mutableStateOf("any") }
    var editingAtomId by rememberSaveable { mutableStateOf<String?>(null) }
    var correctionText by rememberSaveable { mutableStateOf("") }
    val colors = MiuixTheme.colorScheme
    val layers = listOf("any", "fact", "experience", "relationship", "goal", "skill", "note")
    val filteredTimeline = state.memoryTimeline.filter { item ->
        (selectedLayer == "any" || item.layer == selectedLayer) &&
            (searchText.isBlank() || item.content.contains(searchText, ignoreCase = true))
    }
    val preview = state.memoryRecallPreview

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.memory_workbench_domain_intro),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
            state.memoryDomainConsents.forEach { consent ->
                SwitchPreference(
                    title = memoryDomainTitle(consent.domain),
                    summary = memoryDomainSummary(consent.domain, consent.retentionDays),
                    checked = consent.enabled,
                    enabled = !state.isPolicyUpdating,
                    onCheckedChange = { onAction(AgentMemoryAction.SetMemoryDomainEnabled(consent.domain, it)) },
                )
            }
            SwitchPreference(
                title = stringResource(R.string.memory_workbench_routing_enable),
                summary = stringResource(R.string.memory_workbench_routing_summary),
                checked = state.layeredRecallEnabled,
                enabled = !state.isPolicyUpdating,
                onCheckedChange = { onAction(AgentMemoryAction.ToggleLayeredRecall(it)) },
            )
            Text(
                text = stringResource(R.string.memory_workbench_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = searchText,
                    onValueChange = { searchText = it.take(500) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    singleLine = true,
                    textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    decorationBox = { innerTextField ->
                        Box {
                            if (searchText.isBlank()) {
                                Text(
                                    text = stringResource(R.string.memory_workbench_search_hint),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colors.onSurfaceVariantSummary,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                TextButton(
                    text = stringResource(R.string.memory_workbench_search),
                    enabled = !state.isMemorySearching && searchText.isNotBlank(),
                    onClick = { onAction(AgentMemoryAction.SearchMemory(searchText)) },
                )
            }
            if (state.isMemorySearching) {
                Text(
                    text = stringResource(R.string.memory_workbench_searching),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            preview?.let { recall ->
                val layerText = when (recall.orderedLayers.size) {
                    0 -> stringResource(R.string.memory_workbench_all_layers)
                    1 -> memoryLayerLabel(recall.orderedLayers[0])
                    2 -> memoryLayerLabel(recall.orderedLayers[0]) + " · " + memoryLayerLabel(recall.orderedLayers[1])
                    else -> memoryLayerLabel(recall.orderedLayers[0]) + " · " +
                        memoryLayerLabel(recall.orderedLayers[1]) + " · " + memoryLayerLabel(recall.orderedLayers[2])
                }
                Text(
                    text = stringResource(
                        R.string.memory_workbench_route,
                        memoryIntentLabel(recall.intent),
                        layerText,
                        recall.keywordCandidateCount,
                        recall.vectorCandidateCount,
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
                if (!recall.routingEnabled) {
                    Text(
                        text = stringResource(R.string.memory_workbench_shadow_mode),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                    )
                    if (recall.comparisonItems.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.memory_workbench_shadow_preview,
                                recall.comparisonItems.take(3).joinToString(" · ") { it.text },
                            ),
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.memory_workbench_results),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.primary,
                )
                if (recall.items.isEmpty()) {
                    Text(
                        text = stringResource(R.string.memory_workbench_no_results),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                    )
                } else {
                    recall.items.forEach { item ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = item.text,
                                style = MiuixTheme.textStyles.footnote1,
                                color = colors.onSurface,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = memoryLayerLabel(item.layer),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colors.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!state.readOnly) {
                                    TextButton(
                                        text = stringResource(R.string.memory_workbench_correct),
                                        enabled = !state.isCorrectingMemory,
                                        onClick = {
                                            editingAtomId = item.atomId
                                            correctionText = item.text
                                        },
                                    )
                                    TextButton(
                                        text = stringResource(R.string.memory_workbench_forget_memory),
                                        onClick = { onAction(AgentMemoryAction.ForgetStructuredFact(item.atomId, item.revision)) },
                                    )
                                }
                            }
                            if (editingAtomId == item.atomId) {
                                BasicTextField(
                                    value = correctionText,
                                    onValueChange = { correctionText = it.take(8_192) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    minLines = 2,
                                    textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
                                    cursorBrush = SolidColor(colors.primary),
                                    decorationBox = { innerTextField ->
                                        Box {
                                            if (correctionText.isBlank()) {
                                                Text(
                                                    text = stringResource(R.string.memory_workbench_correction_hint),
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = colors.onSurfaceVariantSummary,
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                )
                                Row {
                                    TextButton(
                                        text = stringResource(R.string.memory_workbench_cancel),
                                        onClick = { editingAtomId = null; correctionText = "" },
                                    )
                                    TextButton(
                                        text = stringResource(R.string.memory_workbench_save),
                                        enabled = correctionText.isNotBlank() && !state.isCorrectingMemory,
                                        onClick = {
                                            onAction(AgentMemoryAction.CorrectStructuredFact(item.atomId, item.revision, correctionText))
                                            editingAtomId = null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.memory_workbench_timeline),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.primary,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                layers.forEach { layer ->
                    LumenChip(
                        text = if (layer == "any") stringResource(R.string.memory_workbench_all_layers) else memoryLayerLabel(layer),
                        selected = selectedLayer == layer,
                        onClick = { selectedLayer = layer },
                    )
                }
            }
            if (filteredTimeline.isEmpty()) {
                Text(
                    text = stringResource(R.string.memory_workbench_timeline_empty),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            } else {
                filteredTimeline.forEach { item ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = memoryLayerLabel(item.layer),
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = item.occurredAt?.let {
                                    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))
                                } ?: stringResource(R.string.memory_workbench_unknown_date),
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = stringResource(R.string.memory_workbench_forget_source),
                                onClick = { onForgetSource(item.sourceId) },
                            )
                        }
                        Text(
                            text = item.content,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun memoryDomainTitle(domain: String): String = when (domain) {
    "life" -> stringResource(R.string.memory_domain_life)
    "journal" -> stringResource(R.string.memory_domain_journal)
    "together" -> stringResource(R.string.memory_domain_together)
    "creative" -> stringResource(R.string.memory_domain_creative)
    else -> domain
}

@Composable
private fun memoryDomainSummary(domain: String, retentionDays: Int): String = when (domain) {
    "life" -> stringResource(R.string.memory_domain_life_summary, retentionDays)
    "journal" -> stringResource(R.string.memory_domain_journal_summary, retentionDays)
    "together" -> stringResource(R.string.memory_domain_together_summary, retentionDays)
    "creative" -> stringResource(R.string.memory_domain_creative_summary, retentionDays)
    else -> ""
}

@Composable
private fun memoryLayerLabel(layer: String): String = when (layer) {
    "fact" -> stringResource(R.string.memory_layer_fact)
    "experience" -> stringResource(R.string.memory_layer_experience)
    "relationship" -> stringResource(R.string.memory_layer_relationship)
    "goal" -> stringResource(R.string.memory_layer_goal)
    "skill" -> stringResource(R.string.memory_layer_skill)
    "note" -> stringResource(R.string.memory_layer_note)
    else -> layer
}

@Composable
private fun memoryIntentLabel(intent: String): String = when (intent) {
    "current_state" -> stringResource(R.string.memory_intent_current_state)
    "relationship" -> stringResource(R.string.memory_intent_relationship)
    "experience" -> stringResource(R.string.memory_intent_experience)
    "fact" -> stringResource(R.string.memory_intent_fact)
    "goal" -> stringResource(R.string.memory_intent_goal)
    "skill" -> stringResource(R.string.memory_intent_skill)
    else -> stringResource(R.string.memory_intent_general)
}

@Composable
private fun MemoryAuditCard(
    state: AgentMemoryUiState,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    if (state.auditInjections.isEmpty() && state.auditChanges.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.memory_audit_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.memory_audit_injected, state.injectionCount7d),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
            AuditList(
                title = stringResource(R.string.memory_audit_injections),
                items = state.auditInjections,
            )
            AuditList(
                title = stringResource(R.string.memory_audit_changes),
                items = state.auditChanges,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    text = stringResource(R.string.memory_audit_export),
                    onClick = onExport,
                )
                TextButton(
                    text = stringResource(R.string.memory_audit_clear),
                    onClick = onClear,
                )
            }
        }
    }
}

@Composable
private fun AuditList(title: String, items: List<String>) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = title,
        style = MiuixTheme.textStyles.footnote2,
        color = colors.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
    if (items.isEmpty()) {
        Text(
            text = stringResource(R.string.memory_audit_empty),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
    } else {
        items.forEach { item ->
            Text(
                text = "• $item",
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun MemoryProposalCard(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
) {
    if (state.proposals.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.memory_proposals_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.memory_proposals_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            state.proposals.forEach { proposal ->
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        text = "• ${proposal.text}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.memory_proposal_confidence, proposal.confidence),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                    )
                    Row {
                        TextButton(
                            text = stringResource(R.string.memory_proposal_accept),
                            enabled = !state.readOnly,
                            onClick = { onAction(AgentMemoryAction.AcceptProposal(proposal.proposalId)) },
                            minHeight = 28.dp,
                            insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        )
                        TextButton(
                            text = stringResource(R.string.memory_proposal_reject),
                            enabled = !state.readOnly,
                            onClick = { onAction(AgentMemoryAction.RejectProposal(proposal.proposalId)) },
                            minHeight = 28.dp,
                            insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredMemorySummaryCard(
    state: AgentMemoryUiState,
    onSummarize: () -> Unit,
    onForget: (String, Int) -> Unit,
    onAction: (AgentMemoryAction) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenAllFacts: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.ui_structured_memory_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.isEditingPerson && !state.readOnly) {
                EditablePersonRow(
                    label = stringResource(R.string.memory_person_name),
                    value = state.personDraftName,
                    onChange = { onAction(AgentMemoryAction.PersonNameChanged(it)) },
                )
                EditablePersonRow(
                    label = stringResource(R.string.memory_person_address),
                    value = state.personDraftAddress,
                    onChange = { onAction(AgentMemoryAction.PersonAddressChanged(it)) },
                )
                EditablePersonRow(
                    label = stringResource(R.string.memory_person_relation),
                    value = state.personDraftRelation,
                    onChange = { onAction(AgentMemoryAction.PersonRelationChanged(it)) },
                )
                EditablePersonRow(
                    label = stringResource(R.string.memory_person_note),
                    value = state.personDraftNote,
                    onChange = { onAction(AgentMemoryAction.PersonNoteChanged(it)) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.memory_person_weight),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "−",
                        onClick = { onAction(AgentMemoryAction.PersonWeightChanged(state.personDraftWeight - 5)) },
                        minHeight = 28.dp,
                    )
                    Text(
                        text = state.personDraftWeight.toString(),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurface,
                    )
                    TextButton(
                        text = "+",
                        onClick = { onAction(AgentMemoryAction.PersonWeightChanged(state.personDraftWeight + 5)) },
                        minHeight = 28.dp,
                    )
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.memory_person_cancel),
                        onClick = { onAction(AgentMemoryAction.CancelPersonEdit) },
                    )
                    TextButton(
                        text = stringResource(R.string.memory_person_save),
                        onClick = { onAction(AgentMemoryAction.SavePerson) },
                    )
                }
            } else {
                if (state.personName.isNotBlank() || state.personRelation.isNotBlank()) {
                    val displayName = state.personName.ifBlank {
                        stringResource(R.string.memory_person_unknown_name)
                    }
                    val displayRelation = state.personRelation.ifBlank {
                        stringResource(R.string.memory_person_unknown_relation)
                    }
                    Text(
                        text = stringResource(
                            R.string.ui_structured_memory_person,
                            displayName,
                            displayRelation,
                            state.personWeight,
                        ),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (!state.readOnly) {
                    TextButton(
                        text = stringResource(R.string.memory_person_edit),
                        enabled = !state.isLoading,
                        onClick = { onAction(AgentMemoryAction.EditPerson) },
                        minHeight = 30.dp,
                    )
                }
            }
            if (state.structuredFacts.isEmpty()) {
                Text(
                    text = stringResource(R.string.ui_structured_memory_empty),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.ui_structured_memory_facts),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
                state.structuredFactItems.take(5).forEach { fact ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "• ${fact.text}",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 1.dp),
                            )
                            factKindLabel(fact.kind)?.let { label ->
                                Text(
                                    text = label,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colors.primary,
                                )
                            }
                        }
                        if (!state.readOnly) {
                            TextButton(
                                text = stringResource(R.string.ui_memory_forget_fact),
                                onClick = { onForget(fact.atomId, fact.revision) },
                                enabled = !state.isSummarizing && !state.isMaintaining,
                                minHeight = 28.dp,
                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    text = stringResource(
                        if (state.isSummarizing) R.string.ui_memory_summarizing else R.string.ui_memory_summarize_now,
                    ),
                    onClick = onSummarize,
                    enabled = !state.readOnly && !state.isSummarizing,
                    modifier = Modifier.padding(top = 8.dp),
                )
                TextButton(
                    text = stringResource(
                        if (state.isMaintaining) R.string.memory_maintaining else R.string.memory_maintain,
                    ),
                    onClick = { onAction(AgentMemoryAction.MaintainMemory) },
                    enabled = !state.readOnly && !state.isMaintaining,
                    modifier = Modifier.padding(top = 8.dp),
                )
                TextButton(
                    text = stringResource(R.string.memory_export),
                    onClick = onExport,
                    enabled = !state.isLoading,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (!state.readOnly) {
                    TextButton(
                        text = stringResource(R.string.memory_import),
                        onClick = onImport,
                        enabled = !state.isLoading,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                TextButton(
                    text = stringResource(R.string.person_memory_open),
                    onClick = onOpenAllFacts,
                    enabled = !state.isLoading,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun EditablePersonRow(label: String, value: String, onChange: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colors.primary,
        )
        BasicTextField(
            state = rememberDraftTextFieldState(value, onChange),
            textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}

@Composable
private fun MemoryDocumentCard(
    state: AgentMemoryUiState,
    mode: MemoryViewMode,
    onModeChange: (MemoryViewMode) -> Unit,
    onDraftChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val overLimit = state.draftBytes > state.maxBytes
    Card(modifier = modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 10.dp,
                    top = 12.dp,
                    bottom = 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Notes,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primary,
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MEMORY.md",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = "${formatBytes(state.draftBytes)} / ${formatBytes(state.maxBytes)}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = if (overLimit) colors.error else colors.onSurfaceVariantSummary,
                )
            }
            MemoryModeSwitch(mode = mode, enabled = !state.isLoading, onModeChange = onModeChange)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(colors.dividerLine),
        )
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator(size = 24.dp)
                }
                else -> Crossfade(targetState = mode, label = "memory_mode") { current ->
                    when (current) {
                        MemoryViewMode.Preview -> MemoryPreview(
                            content = state.draft,
                            onStartEditing = { onModeChange(MemoryViewMode.Edit) },
                        )
                        MemoryViewMode.Edit -> MemoryEditor(
                            value = state.draft,
                            enabled = !state.isSaving,
                            onValueChange = onDraftChange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryPreview(content: String, onStartEditing: () -> Unit) {
    if (content.isBlank()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onStartEditing)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.memory_empty_title),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.ui_core_memory_user_name_long_term_preferences_aa6ff9),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        return
    }
    LazyStaticMarkdown(
        content = content,
        tone = MarkdownTone.Answer,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        overscrollEffect = null,
    )
}

@Composable
private fun MemoryEditor(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = null, indication = null) { focusRequester.requestFocus() }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_core_memory_user_name_long_term_preferences_aa6ff9),
                style = MemoryTextStyle(),
                color = colors.onSurfaceVariantSummary,
            )
        }
        BasicTextField(
            state = rememberDraftTextFieldState(value, onValueChange),
            enabled = enabled,
            textStyle = MemoryTextStyle().copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
    }
}

@Composable
private fun MemoryTextStyle() = MiuixTheme.textStyles.body2.copy(lineHeight = 22.sp)

@Composable
private fun MemoryModeSwitch(
    mode: MemoryViewMode,
    enabled: Boolean,
    onModeChange: (MemoryViewMode) -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val colors = MiuixTheme.colorScheme
    val previewLabel = stringResource(R.string.memory_mode_preview)
    val editLabel = stringResource(R.string.memory_mode_edit)
    val tabs = remember(previewLabel, editLabel) { listOf(previewLabel, editLabel) }
    GlassSegmentedTabRow(
        tabs = tabs,
        selectedIndex = mode.ordinal,
        onSelect = { index ->
            if (enabled) {
                onModeChange(MemoryViewMode.entries[index])
            }
        },
        backdrop = backdrop,
        modifier = Modifier.width(156.dp),
        surfaceAlpha = 0f,
        shadow = null,
        height = 34.dp,
        trackColor = colors.surfaceContainerHigh,
        indicatorColor = colors.surface,
        selectedContentColor = colors.onSurface,
        contentColor = colors.onSurfaceVariantSummary,
    )
}

@Composable
private fun MemorySaveBar(
    state: AgentMemoryUiState,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
) {
    val overLimit = state.draftBytes > state.maxBytes
    AnimatedVisibility(
        visible = !state.isLoading && (state.hasUnsavedChanges || state.isSaving),
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(
                            if (overLimit) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(if (overLimit) R.string.memory_over_limit else R.string.memory_unsaved_changes),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (overLimit) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                )
            }
            TextButton(
                text = stringResource(R.string.memory_discard),
                enabled = !state.isSaving,
                onClick = onDiscard,
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            )
            TextButton(
                text = stringResource(if (state.isSaving) R.string.memory_saving else R.string.memory_save),
                enabled = state.canSave,
                onClick = onSave,
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun factKindLabel(kind: String): String? = when (kind) {
    "note" -> stringResource(R.string.memory_fact_kind_note)
    "experience" -> stringResource(R.string.memory_fact_kind_experience)
    "assertion" -> stringResource(R.string.memory_fact_kind_assertion)
    else -> null
}

private fun formatBytes(bytes: Int): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_024 * 1_024 -> "%.1f KiB".format(bytes / 1_024.0)
    bytes % (1_024 * 1_024) == 0 -> "${bytes / (1_024 * 1_024)} MiB"
    else -> "%.2f MiB".format(bytes / (1_024.0 * 1_024.0))
}

private fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
