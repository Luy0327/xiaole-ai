/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.screens.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import ai.xiaole.app.ui.layout.horizontalCutoutPadding
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.design.LumenLegacySection
import ai.xiaole.app.ui.model.CompanionLifeAction
import ai.xiaole.app.ui.model.CompanionLifeUiState
import ai.xiaole.app.ui.model.CompanionJournalEntryUi
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CompanionLifeScreen(
    state: CompanionLifeUiState,
    onAction: (CompanionLifeAction) -> Unit,
    onRefresh: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    PageScaffold(
        title = stringResource(R.string.companion_life_title),
        onBack = { onAction(CompanionLifeAction.NavigateBack) },
    ) { innerPadding, scrollBehavior, sidePadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .horizontalCutoutPadding()
                .navigationBarsPadding()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = sidePadding + 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StateCard(state)
            PlansCard(state, onToggle = { onAction(CompanionLifeAction.TogglePlan(it)) })
            JournalCard(
                title = stringResource(R.string.companion_life_diary),
                content = state.diary,
                empty = stringResource(R.string.companion_life_empty_diary),
            )
            if (state.dream.isNotBlank()) {
                JournalCard(
                    title = stringResource(R.string.companion_life_dream),
                    content = state.dream,
                    empty = "",
                )
            }
            if (state.diaryHistory.isNotEmpty()) {
                JournalHistoryCard(
                    title = stringResource(R.string.companion_life_diary_history),
                    entries = state.diaryHistory,
                )
            }
            if (state.dreamHistory.isNotEmpty()) {
                JournalHistoryCard(
                    title = stringResource(R.string.companion_life_dream_history),
                    entries = state.dreamHistory,
                )
            }
            GrowthCard(state)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(
                    text = stringResource(
                        if (state.isWritingJournal) R.string.companion_life_writing_journal
                        else R.string.companion_life_write_journal,
                    ),
                    onClick = { onAction(CompanionLifeAction.WriteJournal) },
                    enabled = !state.isWritingJournal,
                )
            }
            state.notice?.let { notice ->
                Text(
                    text = notice,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StateCard(state: CompanionLifeUiState) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.ownerLabel.ifBlank { stringResource(R.string.companion_life_default_role) },
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        if (state.sleepState == "sleeping") R.string.companion_life_sleeping
                        else R.string.companion_life_awake,
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                )
            }
            Text(
                text = stringResource(R.string.companion_life_owner),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = stringResource(R.string.companion_life_energy, state.energy) + "  ·  " +
                    stringResource(R.string.companion_life_mood, state.mood) + "  ·  " +
                    stringResource(R.string.companion_life_fatigue, state.fatigue),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun PlansCard(state: CompanionLifeUiState, onToggle: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_life_today),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.plans.isEmpty()) {
                Text(
                    text = stringResource(R.string.companion_life_empty_plans),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.plans.forEach { plan ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (plan.done) "✓" else "○",
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (plan.done) colors.primary else colors.onSurfaceVariantSummary,
                        )
                        Text(
                            text = plan.title,
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (plan.done) colors.onSurfaceVariantSummary else colors.onSurface,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        TextButton(
                            text = stringResource(
                                if (plan.done) R.string.companion_life_mark_undone
                                else R.string.companion_life_mark_done,
                            ),
                            onClick = { onToggle(plan.planId) },
                            minHeight = 28.dp,
                            insideMargin = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 8.dp,
                                vertical = 2.dp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GrowthCard(state: CompanionLifeUiState) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_life_growth),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.growth.isEmpty()) {
                Text(
                    text = stringResource(R.string.companion_life_empty_growth),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.growth.forEach { event ->
                    Text(
                        text = "• $event",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun JournalHistoryCard(
    title: String,
    entries: List<CompanionJournalEntryUi>,
) {
    val colors = MiuixTheme.colorScheme
    val locale = LocalLocale.current.platformLocale
    var expandedId by remember(title) { mutableStateOf<String?>(entries.firstOrNull()?.journalId) }
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.companion_life_history_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            entries.forEach { entry ->
                val date = java.text.SimpleDateFormat("MM-dd HH:mm", locale)
                    .format(java.util.Date(entry.at))
                val expanded = expandedId == entry.journalId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedId = if (expanded) null else entry.journalId
                        }
                        .padding(top = 10.dp),
                ) {
                    Text(
                        text = "$date${if (expanded) "  ▾" else "  ▸"}",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.primary,
                    )
                    if (expanded) {
                        Text(
                            text = entry.content,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalCard(title: String, content: String, empty: String) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = content.ifBlank { empty },
                style = MiuixTheme.textStyles.footnote1,
                color = if (content.isBlank()) colors.onSurfaceVariantSummary else colors.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
