package io.github.luy.xiaoleai.ui.screens.memory

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.settingsGroupItems
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun LazyListScope.memoryRecordItems(records: List<MemoryRecord>, onSelect: (String) -> Unit) {
    val groups = records.groupBy { if (it.status == MemoryRecordStatus.ACTIVE) it.kind else null }
    for (kind in MemoryKind.entries + listOf(null)) {
        val group = groups[kind]?.associateBy { it.id } ?: continue
        settingsGroupItems(
            key = "memory_${kind?.name ?: "forgotten"}",
            titleRes = kind?.let(::kindTitleRes) ?: R.string.maple_memory_records_section_forgotten,
            rowKeys = group.keys.toList(),
        ) { id ->
            MemoryRecordRow(group.getValue(id)) { onSelect(id) }
        }
    }
}

private enum class RecordDialog { Details, Edit, Forget }

@Composable
internal fun MemoryRecordDialogs(record: MemoryRecord, onDismiss: () -> Unit) {
    var dialog by remember(record.id) { mutableStateOf(RecordDialog.Details) }
    if (dialog == RecordDialog.Details) {
        val detail = record
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            largeScreen = true,
            title = stringResource(R.string.maple_memory_records_detail_title),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = MapleDimens.MemoryContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(text = detail.text, style = MiuixTheme.textStyles.body1)
                Text(
                    text = stringResource(
                        R.string.maple_memory_records_kind,
                        stringResource(kindTitleRes(detail.kind)),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = stringResource(R.string.maple_memory_records_origin, originLabel(detail.origin)),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (detail.conditions.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.maple_memory_records_conditions, detail.conditions),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = stringResource(R.string.maple_memory_records_revision, detail.revision),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            GlassDialogButton(
                onClick = { dialog = RecordDialog.Edit },
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.maple_memory_records_edit),
                    style = MiuixTheme.textStyles.button,
                )
            }
            if (detail.status == MemoryRecordStatus.ACTIVE) {
                DialogActions(
                    confirmText = stringResource(R.string.maple_memory_records_forget),
                    cancelText = stringResource(R.string.maple_memory_records_close),
                    destructive = true,
                    onConfirm = { dialog = RecordDialog.Forget },
                    onCancel = onDismiss,
                )
            } else {
                DialogActions(
                    confirmText = stringResource(R.string.maple_memory_records_restore),
                    cancelText = stringResource(R.string.maple_memory_records_close),
                    onConfirm = {
                        MemoryRecordRepository.restore(detail.id)
                        onDismiss()
                    },
                    onCancel = onDismiss,
                )
            }
        }
    }

    if (dialog == RecordDialog.Edit) {
        val edit = record
        val textState = rememberTextFieldState(edit.text)
        val conditionsState = rememberTextFieldState(edit.conditions)
        var origin by remember(edit.id) { mutableStateOf(edit.origin) }
        var saveError by remember(edit.id) { mutableStateOf<String?>(null) }
        val text = textState.text.toString()
        val conditions = conditionsState.text.toString()
        val changed = text.trim() != edit.text || conditions.trim() != edit.conditions || origin != edit.origin
        val originItems = MemoryOrigin.entries.map { originLabel(it) }
        val originIndex = MemoryOrigin.entries.indexOf(origin).coerceAtLeast(0)
        val saveFailedText = stringResource(R.string.maple_memory_records_save_failed)
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            largeScreen = true,
            title = stringResource(R.string.maple_memory_records_edit_title),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = MapleDimens.MemoryEditDialogMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                GlassTextField(
                    state = textState,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8),
                    label = stringResource(R.string.maple_memory_records_text_label),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassTextField(
                    state = conditionsState,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
                    label = stringResource(R.string.maple_memory_records_conditions_label),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MapleDimens.IconEndPadding),
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.maple_memory_records_origin_label),
                    items = originItems,
                    selectedIndex = originIndex,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        MemoryOrigin.entries.getOrNull(index)?.let { origin = it }
                    },
                    modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
                )
                MapleInlineError(
                    message = saveError ?: text.takeIf { it.trim().isEmpty() }?.let {
                        stringResource(R.string.maple_memory_records_text_required)
                    },
                    modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
                )
            }
            DialogActions(
                confirmText = stringResource(R.string.maple_memory_records_save),
                cancelText = stringResource(R.string.maple_memory_records_close),
                confirmEnabled = text.trim().isNotEmpty() && changed,
                onCancel = onDismiss,
                onConfirm = {
                    val updated = MemoryRecordRepository.correct(
                        id = edit.id,
                        text = text,
                        conditions = conditions,
                        origin = origin,
                    )
                    if (updated == null) {
                        saveError = saveFailedText
                    } else {
                        onDismiss()
                    }
                },
                modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
            )
        }
    }

    if (dialog == RecordDialog.Forget) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_memory_records_forget_confirm_title),
            summary = stringResource(R.string.maple_memory_records_forget_confirm_body),
            onDismissRequest = onDismiss,
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_memory_records_forget),
                cancelText = stringResource(R.string.maple_memory_records_close),
                destructive = true,
                onConfirm = {
                    MemoryRecordRepository.forget(record.id)
                    onDismiss()
                },
                onCancel = onDismiss,
            )
        }
    }
}

@Composable
private fun MemoryRecordRow(record: MemoryRecord, onClick: () -> Unit) {
    val summary = buildList {
        add(originLabel(record.origin))
        if (record.conditions.isNotBlank()) add(record.conditions.take(60))
    }.joinToString(" · ")
    MapleArrowPreference(
        title = record.text.take(120),
        summary = summary,
        onClick = onClick,
    )
}

@Composable
private fun originLabel(origin: MemoryOrigin): String = when (origin) {
    MemoryOrigin.USER_STATED -> stringResource(R.string.maple_memory_origin_user)
    MemoryOrigin.TOOL_OBSERVED -> stringResource(R.string.maple_memory_origin_tool)
    MemoryOrigin.MODEL_INFERRED -> stringResource(R.string.maple_memory_origin_model)
}

private fun kindTitleRes(kind: MemoryKind): Int = when (kind) {
    MemoryKind.WORKING -> R.string.maple_memory_kind_working
    MemoryKind.EPISODIC -> R.string.maple_memory_kind_episodic
    MemoryKind.FACT -> R.string.maple_memory_kind_fact
    MemoryKind.KNOWLEDGE -> R.string.maple_memory_kind_knowledge
    MemoryKind.PROCEDURE -> R.string.maple_memory_kind_procedure
    MemoryKind.REFLECTION -> R.string.maple_memory_kind_reflection
    MemoryKind.SELF -> R.string.maple_memory_kind_self
}
