package io.github.luy.xiaoleai.ui.screens.growth

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.ExperienceRecord
import io.github.luy.xiaoleai.data.model.ExperienceStatus
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import io.github.luy.xiaoleai.ui.components.CommunityHubTopBarEntry
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.maple.MapleArrowPreference
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineError
import io.github.luy.xiaoleai.ui.components.maple.SettingsGroupCard
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.launch

@Composable
internal fun GrowthScreen(onBack: () -> Unit, onOpenCommunityHub: () -> Unit = {}) {
    val experiences by ExperienceRepository.state.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<ExperienceRecord?>(null) }
    var verifyTarget by remember { mutableStateOf<ExperienceRecord?>(null) }
    var revokeTarget by remember { mutableStateOf<ExperienceRecord?>(null) }
    val tags = remember(experiences) { experienceTags(experiences) }
    val pagerState = rememberPagerState(pageCount = { tags.size })
    val scope = rememberCoroutineScope()
    val selectedTag = tags.getOrElse(pagerState.currentPage) { "" }

    LaunchedEffect(tags.size) {
        if (pagerState.currentPage >= tags.size) pagerState.scrollToPage(0)
    }

    ScaffoldPage(
        title = stringResource(R.string.maple_growth_route_title),
        onBack = onBack,
        actions = { CommunityHubTopBarEntry(onClick = onOpenCommunityHub) },
    ) {
        when {
            experiences.isEmpty() -> item(key = "growth_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_growth_empty_title),
                    summary = stringResource(R.string.maple_growth_empty_summary),
                )
            }
            else -> {
                item(key = "growth_skill_tags") {
                    Column(modifier = Modifier.padding(vertical = MapleDimens.PageTopSpacing)) {
                        SmallTitle(
                            text = stringResource(R.string.maple_growth_skill_tags),
                            modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = MapleDimens.PageHorizontal),
                        ) {
                            androidx.compose.foundation.layout.Row {
                                tags.forEachIndexed { index, tag ->
                                    MapleInlineButton(
                                        text = if (tag.isBlank()) {
                                            stringResource(R.string.maple_growth_skill_tag_all)
                                        } else {
                                            tag
                                        },
                                        primary = index == pagerState.targetPage,
                                        onClick = {
                                            scope.launch { pagerState.animateScrollToPage(index) }
                                        },
                                        modifier = Modifier.padding(end = MapleDimens.IconEndPadding),
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "growth_skill_pages") {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = MapleDimens.PhoneModeDialogMaxHeight),
                        key = { tags[it] },
                    ) { page ->
                        val tag = tags[page]
                        val pageExperiences = if (tag.isBlank()) {
                            experiences
                        } else {
                            experiences.filter { tag in it.skillTags() }
                        }
                        GrowthExperiencePage(
                            experiences = pageExperiences,
                            onSelect = { selected = it },
                        )
                    }
                }
                if (selectedTag.isNotBlank()) {
                    item(key = "growth_active_tag") {
                        Text(
                            text = stringResource(R.string.maple_growth_skill_tag_active, selectedTag),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = MapleDimens.PageHorizontal),
                        )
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
                    .heightIn(max = MapleDimens.PhoneModeDialogMaxHeight)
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
                if (detail.skillTags().isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.maple_growth_skill_tags_detail, detail.skillTags().joinToString("、")),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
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
        LaunchedEffect(toVerify.id) { evidenceState.setTextAndPlaceCursorAtEnd(toVerify.evidence) }
        val evidence = evidenceState.text.toString()
        val evidenceError = if (canConfirmExperienceVerification(evidence)) null
        else stringResource(R.string.maple_growth_verify_evidence_required)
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

@Composable
private fun GrowthExperiencePage(
    experiences: List<ExperienceRecord>,
    onSelect: (ExperienceRecord) -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState),
    ) {
        ExperienceStatus.entries.forEach { status ->
            val records = experiences.filter { it.status == status }
            if (records.isNotEmpty()) {
                SettingsGroupCard {
                    SmallTitle(
                        text = stringResource(status.titleRes()),
                        modifier = Modifier.padding(horizontal = MapleDimens.CardContentPadding),
                    )
                    records.forEach { record -> ExperienceRow(record) { onSelect(record) } }
                }
            }
        }
    }
}

internal fun canConfirmExperienceVerification(evidence: String): Boolean = evidence.trim().isNotEmpty()

@Composable
private fun ExperienceRow(record: ExperienceRecord, onClick: () -> Unit) {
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

private fun ExperienceRecord.skillTags(): List<String> = conditions
    .split(',', '，', ';', '；', '|', '/', '#')
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .distinct()
    .take(8)

private fun experienceTags(records: List<ExperienceRecord>): List<String> = buildList {
    add("")
    records.flatMap { it.skillTags() }.distinct().forEach(::add)
}

private fun ExperienceStatus.titleRes(): Int = when (this) {
    ExperienceStatus.CANDIDATE -> R.string.maple_growth_section_candidate
    ExperienceStatus.VERIFIED -> R.string.maple_growth_section_verified
    ExperienceStatus.REVOKED -> R.string.maple_growth_section_revoked
}
