package io.github.luy.xiaoleai.ui.screens.growth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.ExperienceRecord
import io.github.luy.xiaoleai.data.model.ExperienceStatus
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 侧栏「成长」页：经验库按 待验证 / 已验证 / 已撤回 分组。
 * 点开一条可看适用条件、依据与复用次数；待验证的可以标记为已验证，已验证的可以撤回。
 */
@Composable
internal fun GrowthScreen(onBack: () -> Unit) {
    val experiences by ExperienceRepository.state.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<ExperienceRecord?>(null) }
    var verifyTarget by remember { mutableStateOf<ExperienceRecord?>(null) }
    var revokeTarget by remember { mutableStateOf<ExperienceRecord?>(null) }

    ScaffoldPage(
        title = stringResource(R.string.maple_growth_route_title),
        onBack = onBack,
    ) {
        when {
            experiences.isEmpty() -> item(key = "growth_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_growth_empty_title),
                    summary = stringResource(R.string.maple_growth_empty_summary),
                )
            }
            else -> {
                val candidates = experiences.filter { it.status == ExperienceStatus.CANDIDATE }
                val verified = experiences.filter { it.status == ExperienceStatus.VERIFIED }
                val revoked = experiences.filter { it.status == ExperienceStatus.REVOKED }
                if (candidates.isNotEmpty()) {
                    settingsGroup(key = "growth_candidate", titleRes = R.string.maple_growth_section_candidate) {
                        candidates.forEach { record -> ExperienceRow(record) { selected = record } }
                    }
                }
                if (verified.isNotEmpty()) {
                    settingsGroup(key = "growth_verified", titleRes = R.string.maple_growth_section_verified) {
                        verified.forEach { record -> ExperienceRow(record) { selected = record } }
                    }
                }
                if (revoked.isNotEmpty()) {
                    settingsGroup(key = "growth_revoked", titleRes = R.string.maple_growth_section_revoked) {
                        revoked.forEach { record -> ExperienceRow(record) { selected = record } }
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
            title = stringResource(R.string.maple_growth_detail_title),
            onDismissRequest = { selected = null },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(text = detail.statement, style = MiuixTheme.textStyles.body1)
                Text(
                    text = stringResource(
                        R.string.maple_growth_conditions,
                        detail.conditions.ifBlank { stringResource(R.string.maple_growth_no_conditions) },
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (detail.evidence.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.maple_growth_evidence, detail.evidence),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (detail.source.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.maple_growth_source, detail.source),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = stringResource(R.string.maple_growth_reuse_count, detail.reuseCount),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = stringResource(R.string.maple_growth_revision, detail.revision),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            when (detail.status) {
                ExperienceStatus.CANDIDATE -> DialogActions(
                    confirmText = stringResource(R.string.maple_growth_verify),
                    cancelText = stringResource(R.string.maple_growth_close),
                    onConfirm = {
                        verifyTarget = detail
                        selected = null
                    },
                    onCancel = { selected = null },
                )
                ExperienceStatus.VERIFIED -> DialogActions(
                    confirmText = stringResource(R.string.maple_growth_revoke),
                    cancelText = stringResource(R.string.maple_growth_close),
                    destructive = true,
                    onConfirm = {
                        revokeTarget = detail
                        selected = null
                    },
                    onCancel = { selected = null },
                )
                ExperienceStatus.REVOKED -> GlassDialogButton(
                    onClick = { selected = null },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.maple_growth_close),
                        style = MiuixTheme.textStyles.button,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    val toVerify = verifyTarget
    if (toVerify != null) {
        val evidenceState = rememberTextFieldState()
        LaunchedEffect(toVerify.id) {
            evidenceState.setTextAndPlaceCursorAtEnd(toVerify.evidence)
        }
        val evidence = evidenceState.text.toString()
        val evidenceError = if (canConfirmExperienceVerification(evidence)) {
            null
        } else {
            stringResource(R.string.maple_growth_verify_evidence_required)
        }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_growth_verify_confirm_title),
            summary = stringResource(R.string.maple_growth_verify_confirm_body),
            onDismissRequest = { verifyTarget = null },
        ) {
            GlassTextField(
                state = evidenceState,
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
                label = stringResource(R.string.maple_growth_verify_evidence_label),
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            MapleInlineError(
                message = evidenceError,
                modifier = Modifier.padding(top = MapleDimens.IconEndPadding),
            )
            DialogActions(
                confirmText = stringResource(R.string.maple_growth_verify),
                cancelText = stringResource(R.string.maple_growth_close),
                confirmEnabled = canConfirmExperienceVerification(evidence),
                onConfirm = {
                    ExperienceRepository.verify(toVerify.id, evidence.trim())
                    verifyTarget = null
                },
                onCancel = { verifyTarget = null },
            )
        }
    }

    val target = revokeTarget
    if (target != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.maple_growth_revoke_confirm_title),
            summary = stringResource(R.string.maple_growth_revoke_confirm_body),
            onDismissRequest = { revokeTarget = null },
        ) {
            DialogActions(
                confirmText = stringResource(R.string.maple_growth_revoke),
                cancelText = stringResource(R.string.maple_growth_close),
                destructive = true,
                onConfirm = {
                    ExperienceRepository.revoke(target.id)
                    revokeTarget = null
                },
                onCancel = { revokeTarget = null },
            )
        }
    }
}

internal fun canConfirmExperienceVerification(evidence: String): Boolean = evidence.trim().isNotEmpty()

@Composable
private fun ExperienceRow(
    record: ExperienceRecord,
    onClick: () -> Unit,
) {
    val summary = buildList {
        add(
            if (record.conditions.isNotBlank()) {
                stringResource(R.string.maple_growth_conditions, record.conditions)
            } else {
                stringResource(R.string.maple_growth_no_conditions)
            },
        )
        if (record.reuseCount > 0) add(stringResource(R.string.maple_growth_reuse_count, record.reuseCount))
    }.joinToString(" · ")
    MapleArrowPreference(
        title = record.statement.take(120),
        summary = summary,
        onClick = onClick,
    )
}
