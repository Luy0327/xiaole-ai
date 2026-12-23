package io.github.luy.xiaoleai.ui.screens.memory

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import io.github.luy.xiaoleai.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 结构化记忆（七类、三种来源）的管理页：按类型查看、看详情、遗忘与恢复。 */
@Composable
internal fun MemoryRecordsScreen(onBack: () -> Unit) {
    val records by MemoryRecordRepository.state.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<MemoryRecord?>(null) }
    var forgetTarget by remember { mutableStateOf<MemoryRecord?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val queryState = rememberDraftTextFieldState(query) { query = it }

    ScaffoldPage(
        title = stringResource(R.string.maple_memory_records_route_title),
        onBack = onBack,
    ) {
        when {
            records.isEmpty() -> item(key = "memory_records_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_memory_records_empty_title),
                    summary = stringResource(R.string.maple_memory_records_empty_summary),
                )
            }
            else -> {
                item(key = "memory_records_search") {
                    TextField(
                        state = queryState,
                        modifier = Modifier.padding(
                            horizontal = MapleDimens.PageHorizontal,
                            vertical = MapleDimens.PageTopSpacing,
                        ),
                        label = stringResource(R.string.maple_memory_records_search_label),
                        useLabelAsPlaceholder = true,
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
                val keyword = query.trim()
                fun matches(record: MemoryRecord): Boolean =
                    keyword.isEmpty() || record.text.contains(keyword, ignoreCase = true) ||
                        record.conditions.contains(keyword, ignoreCase = true)
                val active = records.filter { it.status == MemoryRecordStatus.ACTIVE && matches(it) }
                val forgotten = records.filter { it.status == MemoryRecordStatus.FORGOTTEN && matches(it) }
                when {
                    active.isEmpty() && forgotten.isEmpty() -> item(key = "memory_records_search_empty") {
                        ListEmptyState(
                            title = stringResource(R.string.maple_memory_records_search_empty_title),
                            summary = stringResource(R.string.maple_memory_records_search_empty_summary),
                        )
                    }
                    else -> {
                        MemoryKind.entries.forEach { kind ->
                            val group = active.filter { it.kind == kind }
                            if (group.isNotEmpty()) {
                                settingsGroup(key = "memory_records_${kind.name}", titleRes = kindTitleRes(kind)) {
                                    group.forEach { record -> MemoryRecordRow(record) { selected = record } }
                                }
                            }
                        }
                        if (forgotten.isNotEmpty()) {
                            settingsGroup(key = "memory_records_forgotten", titleRes = R.string.maple_memory_records_section_forgotten) {
                                forgotten.forEach { record -> MemoryRecordRow(record) { selected = record } }
                            }
                        }
                    }
                }
            }
        }
    }

    val detail = selected
    if (detail != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            largeScreen = true,
            title = stringResource(R.string.maple_memory_records_detail_title),
            onDismissRequest = { selected = null },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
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
            if (detail.status == MemoryRecordStatus.ACTIVE) {
                DialogActions(
                    confirmText = stringResource(R.string.maple_memory_records_forget),
                    cancelText = stringResource(R.string.maple_memory_records_close),
                    destructive = true,
                    onConfirm = {
                        forgetTarget = detail
                        selected = null
                    },
                    onCancel = { selected = null },
                )
            } else {
                DialogActions(
                    confirmText = stringResource(R.string.maple_memory_records_restore),
                    cancelText = stringResource(R.string.maple_memory_records_close),
                    onConfirm = {
                        MemoryRecordRepository.restore(detail.id)
                        selected = null
                    },
                    onCancel = { selected = null },
                )
            }
        }
    }

    val target = forgetTarget
    if (target != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_memory_records_forget_confirm_title),
            summary = stringResource(R.string.maple_memory_records_forget_confirm_body),
            onDismissRequest = { forgetTarget = null },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_memory_records_forget),
                cancelText = stringResource(R.string.maple_memory_records_close),
                destructive = true,
                onConfirm = {
                    MemoryRecordRepository.forget(target.id)
                    forgetTarget = null
                },
                onCancel = { forgetTarget = null },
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
