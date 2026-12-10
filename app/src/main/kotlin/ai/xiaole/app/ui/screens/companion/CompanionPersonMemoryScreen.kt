/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.screens.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ChoiceChip
import ai.xiaole.app.ui.components.ListEmptyState
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.glassOverlayFieldBackgroundColor
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.model.CompanionPersonMemoryAction
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.PersonAnniversaryUi
import ai.xiaole.app.ui.model.PersonCardUi
import ai.xiaole.app.ui.model.PersonFactUi
import ai.xiaole.app.ui.model.PersonSortUi
import ai.xiaole.app.ui.model.PersonSummaryUi
import ai.xiaole.app.ui.model.filterAndSortPeople
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PersonCardPadding = 12.dp
private val PersonGridSpacing = 12.dp
private const val MAX_DRAWER_FACTS = 12

@Composable
internal fun CompanionPersonMemoryScreen(
    state: CompanionPersonMemoryUiState,
    onRefresh: () -> Unit,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    val cards = remember(state.personCards, state.query, state.sort) {
        filterAndSortPeople(state.personCards, state.query, state.sort)
    }
    val rows = remember(cards) { cards.chunked(2) }
    val searchHint = stringResource(R.string.person_memory_search_hint)

    ScaffoldPage(
        title = stringResource(R.string.person_memory_title),
        onBack = { onAction(CompanionPersonMemoryAction.NavigateBack) },
        overlay = {
            PersonDetailSheet(state = state, onAction = onAction)
        },
    ) {
        item(key = "owner") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp),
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
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        item(key = "search") {
            SearchBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PersonCardPadding)
                    .padding(bottom = 8.dp),
                insideMargin = DpSize(0.dp, 0.dp),
                expanded = false,
                onExpandedChange = {},
                inputField = {
                    InputField(
                        query = state.query,
                        onQueryChange = { onAction(CompanionPersonMemoryAction.QueryChanged(it)) },
                        onSearch = { onAction(CompanionPersonMemoryAction.QueryChanged(it)) },
                        expanded = false,
                        onExpandedChange = {},
                        label = searchHint,
                    )
                },
                content = {},
            )
        }
        item(key = "sort") {
            SortRow(state = state, onAction = onAction)
        }
        if (cards.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.person_memory_empty_people),
                    summary = stringResource(R.string.person_memory_empty_people_hint),
                )
            }
        }
        items(rows, key = { row -> row.joinToString("|") { it.userId } }) { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PersonCardPadding)
                    .padding(bottom = PersonGridSpacing),
                horizontalArrangement = Arrangement.spacedBy(PersonGridSpacing),
            ) {
                row.forEach { card ->
                    PersonCard(
                        card = card,
                        onClick = { onAction(CompanionPersonMemoryAction.SelectPerson(card.userId)) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (state.anniversaries.isNotEmpty()) {
            item(key = "anniversaries") {
                AnniversaryCard(state.anniversaries)
            }
        }
        item(key = "recall") {
            RecallTestCard(state = state, onAction = onAction)
        }
        item(key = "summaries") {
            SummaryCard(state = state)
        }
        state.notice?.let { notice ->
            item(key = "notice") {
                Text(
                    text = notice,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SortRow(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    val options = listOf(
        PersonSortUi.Weight to R.string.person_memory_sort_weight,
        PersonSortUi.Recent to R.string.person_memory_sort_recent,
        PersonSortUi.Memory to R.string.person_memory_sort_memory,
        PersonSortUi.Name to R.string.person_memory_sort_name,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PersonCardPadding)
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (sort, label) ->
            ChoiceChip(
                text = stringResource(label),
                selected = state.sort == sort,
                onClick = { onAction(CompanionPersonMemoryAction.SortChanged(sort)) },
            )
        }
    }
}

@Composable
private fun PersonCard(
    card: PersonCardUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(colors.primary.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials(card),
                        style = MiuixTheme.textStyles.body1,
                        color = colors.primary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.displayTitle.ifBlank {
                            stringResource(R.string.memory_person_unknown_name)
                        },
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = card.relationLabel.ifBlank {
                            stringResource(R.string.memory_person_unknown_relation)
                        },
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            WeightBar(
                weight = card.weight,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bandLabel(card.band),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = card.memoryCount.toString(),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun WeightBar(weight: Int, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .height(4.dp)
            .background(colors.onSurface.copy(alpha = 0.1f), CircleShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(weight.coerceIn(0, 100) / 100f)
                .height(4.dp)
                .background(colors.primary, CircleShape),
        )
    }
}

@Composable
private fun AnniversaryCard(anniversaries: List<PersonAnniversaryUi>) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PersonCardPadding)
            .padding(bottom = PersonGridSpacing),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_anniversaries),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            anniversaries.forEach { anniversary ->
                Text(
                    text = "• ${anniversary.month.toString().padStart(2, '0')}-" +
                        "${anniversary.day.toString().padStart(2, '0')} ${anniversary.label}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun RecallTestCard(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PersonCardPadding)
            .padding(bottom = PersonGridSpacing),
    ) {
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
                state.recallResults.forEach { hit ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = if (hit.fromVector) "≈${hit.score}" else hit.score,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.primary,
                            modifier = Modifier.width(40.dp),
                        )
                        Text(
                            text = hit.text,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(state: CompanionPersonMemoryUiState) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PersonCardPadding)
            .padding(bottom = PersonGridSpacing),
    ) {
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
                state.summaries.forEach { SummaryRow(it) }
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

@Composable
private fun PersonDetailSheet(
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
) {
    val card = state.selectedCard
    var confirmRemove by remember(card?.userId) { mutableStateOf(false) }
    GlassDialog(
        show = confirmRemove,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.person_memory_remove_confirm_title),
        summary = stringResource(R.string.person_memory_remove_confirm_summary),
        onDismissRequest = { confirmRemove = false },
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = { confirmRemove = false },
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    confirmRemove = false
                    onAction(CompanionPersonMemoryAction.RemoveCard)
                },
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.person_memory_remove_card), style = MiuixTheme.textStyles.button)
            }
        }
    }
    GlassBottomSheet(
        show = card != null,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = stringResource(R.string.person_memory_detail_title),
        onDismissRequest = { onAction(CompanionPersonMemoryAction.ClosePerson) },
        onDismissFinished = {},
        insideMargin = DpSize(0.dp, 0.dp),
    ) { innerPadding ->
        card?.let {
            PersonDetailBody(
                card = it,
                state = state,
                onAction = { action ->
                    if (action == CompanionPersonMemoryAction.RemoveCard) confirmRemove = true
                    else onAction(action)
                },
                contentPadding = innerPadding,
            )
        }
    }
}

@Composable
private fun PersonDetailBody(
    card: PersonCardUi,
    state: CompanionPersonMemoryUiState,
    onAction: (CompanionPersonMemoryAction) -> Unit,
    contentPadding: PaddingValues,
) {
    val colors = MiuixTheme.colorScheme
    val displayName = card.displayTitle.ifBlank { stringResource(R.string.memory_person_unknown_name) }
    val facts = remember(card, state.facts) { factsForPerson(card, state.facts) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(colors.primary.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials(card),
                    style = MiuixTheme.textStyles.title3,
                    color = colors.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MiuixTheme.textStyles.title3,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = listOf(card.userId, card.relationLabel)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }

        Text(
            text = stringResource(R.string.memory_person_weight),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.primary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = state.draftWeight.toFloat(),
                onValueChange = { onAction(CompanionPersonMemoryAction.WeightChanged(it.toInt())) },
                valueRange = 0f..100f,
                steps = 99,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${state.draftWeight} · ${bandLabel(bandOf(state.draftWeight))}",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurface,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Text(
            text = stringResource(R.string.person_memory_weight_hint),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )

        EditableField(
            label = stringResource(R.string.memory_person_name),
            value = state.draftName,
            onChange = { onAction(CompanionPersonMemoryAction.NameChanged(it)) },
        )
        EditableField(
            label = stringResource(R.string.memory_person_address),
            value = state.draftAddress,
            onChange = { onAction(CompanionPersonMemoryAction.AddressChanged(it)) },
        )
        EditableField(
            label = stringResource(R.string.memory_person_relation),
            value = state.draftRelation,
            onChange = { onAction(CompanionPersonMemoryAction.RelationChanged(it)) },
        )
        EditableField(
            label = stringResource(R.string.memory_person_note),
            value = state.draftNote,
            onChange = { onAction(CompanionPersonMemoryAction.NoteChanged(it)) },
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                text = stringResource(R.string.person_memory_remember_these),
                onClick = { onAction(CompanionPersonMemoryAction.SavePerson) },
                enabled = !state.isSavingPerson,
                minHeight = 34.dp,
            )
            TextButton(
                text = stringResource(R.string.person_memory_return_weight),
                onClick = { onAction(CompanionPersonMemoryAction.ReturnWeightToAuto) },
                enabled = !state.isResettingWeight,
                minHeight = 34.dp,
            )
        }

        Text(
            text = stringResource(R.string.person_memory_memories_count, facts.size),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (!card.isLocal) {
            Text(
                text = stringResource(R.string.person_memory_count_approx),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        }
        if (facts.isEmpty()) {
            Text(
                text = stringResource(R.string.person_memory_empty_facts),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        } else {
            facts.take(MAX_DRAWER_FACTS).forEach { fact ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fact.text,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.onSurfaceVariantSummary,
                        )
                        val meta = buildList {
                            if (fact.pinned) add(stringResource(R.string.person_memory_pinned))
                            factKind(fact.kind)?.let(::add)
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
                        onClick = {
                            onAction(CompanionPersonMemoryAction.Forget(fact.atomId, fact.revision))
                        },
                        minHeight = 28.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.person_memory_forget_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        }

        if (!card.isLocal) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    text = stringResource(R.string.person_memory_merge_into),
                    onClick = { onAction(CompanionPersonMemoryAction.MergePerson(card.userId)) },
                    minHeight = 34.dp,
                )
                        TextButton(
                            text = stringResource(R.string.person_memory_remove_card),
                            onClick = { onAction(CompanionPersonMemoryAction.RemoveCard) },
                    enabled = !state.isRemovingCard,
                    minHeight = 34.dp,
                )
            }
            Text(
                text = stringResource(R.string.person_memory_remove_card_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun EditableField(label: String, value: String, onChange: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colors.primary,
        )
        BasicTextField(
            state = rememberDraftTextFieldState(value, onChange),
            textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    glassOverlayFieldBackgroundColor(),
                    androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

private fun factsForPerson(card: PersonCardUi, facts: List<PersonFactUi>): List<PersonFactUi> {
    if (card.isLocal) return facts
    val tokens = listOf(card.displayName, card.addressName).filter { it.length >= 2 }
    if (tokens.isEmpty()) return emptyList()
    return facts.filter { fact -> tokens.any { fact.text.contains(it, ignoreCase = true) } }
}

private fun initials(card: PersonCardUi): String {
    val title = card.displayTitle.ifBlank { card.userId }
    return title.trim().take(1).ifBlank { "?" }.uppercase()
}

private fun bandOf(weight: Int): String =
    ai.xiaole.app.agent.memory.people.MemoryWeightCalculator.band(weight)

@Composable
private fun bandLabel(band: String): String = stringResource(
    when (band) {
        "imprint" -> R.string.person_memory_band_imprint
        "important" -> R.string.person_memory_band_important
        "close" -> R.string.person_memory_band_close
        "familiar" -> R.string.person_memory_band_familiar
        "acquaintance" -> R.string.person_memory_band_acquaintance
        else -> R.string.person_memory_band_stranger
    },
)

@Composable
private fun factKind(kind: String): String? = when (kind) {
    "note" -> stringResource(R.string.memory_fact_kind_note)
    "experience" -> stringResource(R.string.memory_fact_kind_experience)
    "assertion" -> stringResource(R.string.memory_fact_kind_assertion)
    else -> null
}
