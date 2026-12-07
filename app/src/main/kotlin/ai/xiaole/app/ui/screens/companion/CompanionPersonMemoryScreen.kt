/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.model.CompanionPersonMemoryAction
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.PersonAnniversaryUi
import ai.xiaole.app.ui.model.PersonFactUi
import ai.xiaole.app.ui.model.PersonProfileUi
import ai.xiaole.app.ui.model.PersonSummaryUi
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CompanionPersonMemoryScreen(
    state: CompanionPersonMemoryUiState,
    onRefresh: () -> Unit,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    PageScaffold(
        title = stringResource(R.string.person_memory_title),
        onBack = { onAction(CompanionPersonMemoryAction.NavigateBack) },
    ) { innerPadding, _, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = state.ownerLabel.ifBlank { stringResource(R.string.companion_life_default_role) },
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.person_memory_owner),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            FactCard(state, onAction)
            RecallTestCard(state, onAction)
            AnniversaryCard(state)
            PeopleCard(state, onAction)
            SummaryCard(state)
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
private fun FactCard(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.person_memory_facts),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.facts.isEmpty()) {
                Text(
                    text = stringResource(R.string.person_memory_empty_facts),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.facts.forEach { fact ->
                    FactRow(fact, onForget = { onAction(CompanionPersonMemoryAction.Forget(fact.atomId, fact.revision)) })
                }
            }
        }
    }
}

@Composable
private fun FactRow(fact: PersonFactUi, onForget: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fact.text,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            val pinnedLabel = stringResource(R.string.person_memory_pinned)
            val meta = buildList {
                if (fact.pinned) add(pinnedLabel)
                if (fact.kind.isNotBlank()) add(fact.kind)
                if (fact.dimension.isNotBlank()) add(fact.dimension)
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                )
            }
        }
        TextButton(
            text = stringResource(R.string.ui_memory_forget_fact),
            onClick = onForget,
            minHeight = 28.dp,
            insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun RecallTestCard(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.person_memory_recall_test),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.person_memory_recall_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    state = rememberDraftTextFieldState(state.recallQuery) {
                        onAction(CompanionPersonMemoryAction.RecallQueryChanged(it))
                    },
                    textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.person_memory_recall_run),
                    onClick = { onAction(CompanionPersonMemoryAction.RunRecall) },
                    enabled = !state.isTestingRecall && state.recallQuery.isNotBlank(),
                    minHeight = 30.dp,
                )
            }
            if (state.recallResults.isEmpty()) {
                Text(
                    text = stringResource(R.string.person_memory_recall_empty),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                state.recallResults.forEach { result ->
                    Text(
                        text = "• $result",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleCard(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    if (state.people.size <= 1) return
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.person_memory_people),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            state.people.forEach { person ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = person.displayName.ifBlank { person.userId },
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.onSurface,
                        )
                        if (person.relationLabel.isNotBlank() || person.weight > 0) {
                            Text(
                                text = listOf(person.relationLabel, person.weight.toString())
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.onSurfaceVariantSummary,
                            )
                        }
                    }
                    if (person.userId != "local") {
                        TextButton(
                            text = stringResource(R.string.person_memory_merge_into),
                            onClick = { onAction(CompanionPersonMemoryAction.MergePerson(person.userId)) },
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
private fun AnniversaryCard(state: CompanionPersonMemoryUiState) {
    if (state.anniversaries.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_anniversaries),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            state.anniversaries.forEach { anniversary ->
                AnniversaryRow(anniversary)
            }
        }
    }
}

@Composable
private fun AnniversaryRow(anniversary: PersonAnniversaryUi) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = "${anniversary.month.toString().padStart(2, '0')}-" +
            "${anniversary.day.toString().padStart(2, '0')} ${anniversary.label}",
        style = MiuixTheme.textStyles.footnote1,
        color = colors.onSurfaceVariantSummary,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun SummaryCard(state: CompanionPersonMemoryUiState) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.person_memory_summaries),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.summaries.isEmpty()) {
                Text(
                    text = stringResource(R.string.person_memory_empty_summaries),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.summaries.forEach { summary ->
                    SummaryRow(summary)
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(summary: PersonSummaryUi) {
    val colors = MiuixTheme.colorScheme
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = summary.content,
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurface,
        )
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", locale)
            .format(java.util.Date(summary.windowEnd))
        Text(
            text = "$date · ${summary.state}",
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
    }
}
