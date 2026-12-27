package io.github.luy.xiaoleai.ui.screens.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.MapleIcons
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.TopBarActionButton
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleCrossfade
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleErrorState
import io.github.luy.xiaoleai.ui.components.maple.MapleExpand
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleRowIconButton
import io.github.luy.xiaoleai.ui.components.maple.SettingsGroupCard
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateContentSize
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import io.github.luy.xiaoleai.ui.markdown.LazyStaticMarkdown
import io.github.luy.xiaoleai.ui.markdown.MarkdownTone
import io.github.luy.xiaoleai.ui.model.AgentMemoryAction
import io.github.luy.xiaoleai.ui.model.AgentMemoryUiState
import java.text.NumberFormat
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class MemoryViewMode { Preview, Edit }

@Composable
internal fun AgentMemoryScreen(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
    records: List<MemoryRecord> = emptyList(),
    /** 组内记忆页复用本页时传入分组名作标题。 */
    title: String? = null,
    /** 替换顶部的记忆开关分组（组内记忆页放分组信息与操作）；为 null 时显示全局记忆的设置。 */
    header: (@Composable () -> Unit)? = null,
    /** 额外的弹窗（组内记忆页的重命名、删除确认），放在页面浮层里。 */
    extraOverlay: @Composable () -> Unit = {},
) {
    var showClearDialog by remember { mutableStateOf(false) }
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
    val document = rememberDraftTextFieldState(state.draft) { onAction(AgentMemoryAction.DraftChanged(it)) }
    val search = rememberTextFieldState()
    val keyword = search.text.toString().trim()
    val filtered = remember(records, keyword) {
        if (keyword.isEmpty()) records else records.filter {
            it.text.contains(keyword, ignoreCase = true) || it.conditions.contains(keyword, ignoreCase = true)
        }
    }
    val match = remember(state.draft, keyword) { memoryDocumentMatch(state.draft, keyword) }
    var pendingSelection by remember { mutableStateOf<TextRange?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val ready = !state.isLoading && state.loadError == null
    val canClear = ready && !state.isSaving && state.draft.isNotEmpty() && keyword.isEmpty()
    val haptics = rememberMapleHaptics()

    val pageTitle = title ?: stringResource(R.string.ui_memory_b55ff5)
    ScaffoldPage(
        title = pageTitle,
        modifier = Modifier.imePadding(),
        onBack = { onAction(AgentMemoryAction.NavigateBack) },
        actions = {
            TopBarActionButton(
                icon = MapleIcons.Delete,
                contentDescription = stringResource(R.string.maple_memory_clear_document),
                enabled = canClear,
                onClick = { showClearDialog = true },
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()
            GlassDialog(
                show = showClearDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.maple_memory_clear_document),
                summary = stringResource(R.string.maple_memory_clear_document_summary),
                onDismissRequest = { showClearDialog = false },
            ) {
                DialogActions(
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

            extraOverlay()
            selectedId?.let { id ->
                val record = records.firstOrNull { it.id == id }
                if (record != null) MemoryRecordDialogs(record) { selectedId = null }
            }

            val activeNotice = state.notice ?: retainedNotice
            GlassDialog(
                show = state.notice != null,
                backdrop = overlayBackdrop,
                title = pageTitle,
                summary = activeNotice,
                onDismissRequest = { onAction(AgentMemoryAction.DismissNotice) },
                onDismissFinished = { if (state.notice == null) retainedNotice = null },
            ) {
                GlassDialogButton(
                    onClick = {
                        haptics.click()
                        onAction(AgentMemoryAction.DismissNotice)
                    },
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
        bottomBar = {
            Column(Modifier.navigationBarsPadding().padding(bottom = MapleDimens.GroupSpacing)) {
                MemorySaveBar(
                    visible = ready && (state.hasUnsavedChanges || state.isSaving),
                    isSaving = state.isSaving,
                    canSave = state.canSave,
                    overLimit = state.draftBytes > state.maxBytes,
                    onDiscard = { onAction(AgentMemoryAction.DraftChanged(state.savedContent)) },
                    onSave = { onAction(AgentMemoryAction.Save) },
                )
            }
        },
    ) {
        item(key = "memory_settings") {
            if (header != null) {
                header()
            } else {
                MemorySettingsGroup(
                    enabled = state.enabled,
                    autoUpdate = state.autoUpdate,
                    isLoading = !ready,
                    coreBudgetChars = state.coreBudgetChars,
                    onAction = onAction,
                )
            }
        }
        if (header == null) {
            item(key = "memory_search") {
                MemorySearch(search, modifier = mapleAnimateItem())
            }
        }
        when {
            state.isLoading -> item(key = "memory_loading") {
                MapleLoadingState(text = stringResource(R.string.maple_state_loading), modifier = mapleAnimateItem())
            }
            state.loadError != null -> item(key = "memory_error") {
                MapleErrorState(
                    message = state.loadError,
                    onAction = { onAction(AgentMemoryAction.Retry) },
                    modifier = mapleAnimateItem(),
                )
            }
            keyword.isEmpty() -> item(key = "memory_document") {
                MemoryDocumentCard(
                    state = state,
                    mode = mode,
                    onModeChange = { mode = it },
                    modifier = mapleAnimateItem(),
                ) {
                    MemoryEditor(
                        document = document,
                        enabled = !state.isSaving,
                        pendingSelection = pendingSelection,
                        onSelectionApplied = { pendingSelection = null },
                    )
                }
            }
            match != null -> settingsGroup(key = "memory_document_match") {
                MapleArrowPreference(
                    title = stringResource(R.string.maple_memory_document),
                    summary = match.excerpt,
                    enabled = !state.isSaving,
                    onClick = {
                        focus.clearFocus()
                        pendingSelection = match.selection
                        search.clearText()
                        mode = MemoryViewMode.Edit
                    },
                )
            }
            filtered.isEmpty() -> item(key = "memory_no_matches") {
                ListEmptyState(
                    title = stringResource(R.string.maple_memory_records_search_empty_title),
                    summary = stringResource(R.string.maple_memory_records_search_empty_summary),
                    modifier = mapleAnimateItem(),
                )
            }
        }
        memoryRecordItems(filtered) { id ->
            focus.clearFocus()
            selectedId = id
        }
    }
}

private data class MemoryDocumentMatch(val excerpt: String, val selection: TextRange)

private fun memoryDocumentMatch(draft: String, keyword: String): MemoryDocumentMatch? {
    if (keyword.isEmpty()) return null
    val start = draft.indexOf(keyword, ignoreCase = true)
    if (start < 0) return null
    val end = start + keyword.length
    val excerpt = draft.substring((start - 40).coerceAtLeast(0), (end + 60).coerceAtMost(draft.length))
    return MemoryDocumentMatch(excerpt.replace('\n', ' ').trim(), TextRange(start, end))
}

@Composable
private fun MemorySearch(search: TextFieldState, modifier: Modifier) {
    GlassTextField(
        state = search,
        modifier = modifier.fillMaxWidth().padding(horizontal = MapleDimens.PageHorizontal)
            .padding(bottom = MapleDimens.GroupSpacing),
        label = stringResource(R.string.maple_memory_records_search_label),
        useLabelAsPlaceholder = true,
        lineLimits = TextFieldLineLimits.SingleLine,
        leadingIcon = {
            Icon(
                imageVector = MapleIcons.Search,
                contentDescription = null,
                modifier = Modifier.size(MapleDimens.ButtonIconSize),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        },
        trailingIcon = {
            if (search.text.isNotEmpty()) {
                MapleRowIconButton(
                    icon = MapleIcons.SearchBoxClear,
                    contentDescription = stringResource(R.string.maple_memory_search_clear),
                    onClick = { search.clearText() },
                )
            }
        },
    )
}

@Composable
private fun MemorySettingsGroup(
    enabled: Boolean,
    autoUpdate: Boolean,
    isLoading: Boolean,
    coreBudgetChars: Int,
    onAction: (AgentMemoryAction) -> Unit,
) {
    SettingsGroupCard {
        SwitchPreference(
            title = stringResource(R.string.ui_enable_memory_4b69b7),
            summary = stringResource(R.string.ui_after_closing_no_memory_will_be_injected_and_the_mod_db3d23),
            checked = enabled,
            enabled = !isLoading,
            onCheckedChange = { onAction(AgentMemoryAction.ToggleEnabled(it)) },
        )
        // 记忆自动更新：本地开关，运行时由 AgentModelClient 读取并附加说明。
        SwitchPreference(
            title = stringResource(R.string.data_memory_auto_update),
            summary = stringResource(
                if (enabled) R.string.data_memory_auto_update_summary else R.string.data_memory_auto_update_needs_memory,
            ),
            checked = autoUpdate && enabled,
            enabled = !isLoading && enabled,
            onCheckedChange = { onAction(AgentMemoryAction.ToggleAutoUpdate(it)) },
        )
        BasicComponent(
            title = stringResource(R.string.ui_core_memory_injection_budget_48b5d5),
            summary = stringResource(R.string.memory_budget_summary, formatNumber(coreBudgetChars)),
        )
    }
}

@Composable
private fun MemoryDocumentCard(
    state: AgentMemoryUiState,
    mode: MemoryViewMode,
    onModeChange: (MemoryViewMode) -> Unit,
    modifier: Modifier = Modifier,
    editor: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val overLimit = state.draftBytes > state.maxBytes
    SettingsGroupCard(modifier = modifier.mapleAnimateContentSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = MapleDimens.CardContentPadding,
                    end = MapleDimens.IconEndPadding,
                    top = MapleDimens.GroupSpacing,
                    bottom = MapleDimens.GroupSpacing,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Notes,
                contentDescription = null,
                modifier = Modifier.size(MapleDimens.ButtonIconSize),
                tint = colors.primary,
            )
            Spacer(Modifier.width(MapleDimens.IconEndPadding))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.maple_memory_document),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.maple_memory_document_size,
                        formatBytes(state.draftBytes),
                        formatBytes(state.maxBytes),
                    ),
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
        MapleCrossfade(
            state = mode,
            modifier = Modifier.fillMaxWidth().heightIn(max = MapleDimens.MemoryContentMaxHeight),
        ) { current ->
            when (current) {
                MemoryViewMode.Preview -> MemoryPreview(
                    content = state.draft,
                    onStartEditing = { onModeChange(MemoryViewMode.Edit) },
                )
                MemoryViewMode.Edit -> editor()
            }
        }
    }
}

@Composable
private fun MemoryPreview(content: String, onStartEditing: () -> Unit) {
    val haptics = rememberMapleHaptics()
    if (content.isBlank()) {
        ListEmptyState(
            title = stringResource(R.string.memory_empty_title),
            modifier = Modifier.clickable {
                haptics.click()
                onStartEditing()
            },
        )
        return
    }
    LazyStaticMarkdown(
        content = content,
        tone = MarkdownTone.Answer,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(MapleDimens.CardContentPadding),
        overscrollEffect = null,
    )
}

@Composable
private fun MemoryEditor(
    document: TextFieldState,
    enabled: Boolean,
    pendingSelection: TextRange?,
    onSelectionApplied: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(pendingSelection) {
        if (pendingSelection != null) {
            if (pendingSelection.end <= document.text.length) {
                focusRequester.requestFocus()
                document.edit { selection = pendingSelection }
            }
            onSelectionApplied()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MapleDimens.TextAreaMinHeight)
            .clickable(interactionSource = null, indication = null) { focusRequester.requestFocus() }
            .verticalScroll(rememberScrollState())
            .padding(MapleDimens.CardContentPadding),
    ) {
        if (document.text.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_core_memory_user_name_long_term_preferences_aa6ff9),
                style = MemoryTextStyle(),
                color = colors.onSurfaceVariantSummary,
            )
        }
        BasicTextField(
            state = document,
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
    val haptics = rememberMapleHaptics()
    GlassSegmentedTabRow(
        tabs = tabs,
        selectedIndex = mode.ordinal,
        onSelect = { index ->
            if (enabled) {
                if (index != mode.ordinal) haptics.step()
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
    visible: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    overLimit: Boolean,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
) {
    MapleExpand(visible = visible) {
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
            MapleInlineButton(
                text = stringResource(R.string.memory_discard),
                enabled = !isSaving,
                onClick = onDiscard,
            )
            MapleInlineButton(
                text = stringResource(if (isSaving) R.string.memory_saving else R.string.memory_save),
                enabled = canSave,
                primary = true,
                onClick = onSave,
            )
        }
    }
}

private fun formatBytes(bytes: Int): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_024 * 1_024 -> "%.1f KiB".format(bytes / 1_024.0)
    bytes % (1_024 * 1_024) == 0 -> "${bytes / (1_024 * 1_024)} MiB"
    else -> "%.2f MiB".format(bytes / (1_024.0 * 1_024.0))
}

private fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
