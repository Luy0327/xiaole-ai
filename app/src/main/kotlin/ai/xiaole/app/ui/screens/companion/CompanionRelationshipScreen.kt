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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import ai.xiaole.app.ui.layout.horizontalCutoutPadding
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.design.LumenPageSection
import ai.xiaole.app.ui.design.LumenTextField
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun CompanionRelationshipScreen(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
    onRefresh: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    PageScaffold(
        title = stringResource(R.string.companion_relationship_title),
        onBack = { onAction(CompanionRelationshipAction.NavigateBack) },
    ) { innerPadding, scrollBehavior, sidePadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .horizontalCutoutPadding()
                .imePadding()
                .navigationBarsPadding()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = sidePadding + 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileCard(state, onAction)
            ProactiveEntryCard(state, onAction)
            AnniversaryCard(state, onAction)
            RelationshipChangesCard(state)
            state.notice?.let { notice ->
                Text(
                    text = notice,
                    style = LumenType.Footnote,
                    color = Lumen.identityContent,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ProfileCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = Lumen.colors
    LumenPageSection(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = state.ownerLabel.ifBlank { stringResource(R.string.companion_life_default_role) },
                style = LumenType.Body1,
                fontWeight = FontWeight.Medium,
                color = colors.label1,
            )
            Text(
                text = stringResource(R.string.companion_relationship_owner),
                style = LumenType.Footnote,
                color = colors.label2,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            EditableRow(
                label = stringResource(R.string.companion_relationship_nickname),
                value = state.nickname,
                onChange = { onAction(CompanionRelationshipAction.NicknameChanged(it)) },
            )
            EditableRow(
                label = stringResource(R.string.companion_relationship_relation),
                value = state.relationLabel,
                onChange = { onAction(CompanionRelationshipAction.RelationChanged(it)) },
            )
            EditableRow(
                label = stringResource(R.string.companion_relationship_interaction),
                value = state.interaction,
                onChange = { onAction(CompanionRelationshipAction.InteractionChanged(it)) },
            )
            EditableRow(
                label = stringResource(R.string.companion_relationship_boundary),
                value = state.boundary,
                onChange = { onAction(CompanionRelationshipAction.BoundaryChanged(it)) },
            )
            EditableRow(
                label = stringResource(R.string.companion_relationship_birthday),
                value = state.birthday,
                onChange = { onAction(CompanionRelationshipAction.BirthdayChanged(it)) },
            )
            TextButton(
                text = stringResource(
                    if (state.isSaving) R.string.companion_relationship_saving
                    else R.string.companion_relationship_save,
                ),
                onClick = { onAction(CompanionRelationshipAction.SaveProfile) },
                enabled = !state.isSaving,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** 主动联系设置已拆到独立页，关系页只保留当前状态摘要和跳转入口。 */
@Composable
private fun ProactiveEntryCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = Lumen.colors
    LumenPageSection(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.companion_proactive_settings),
                    style = LumenType.Body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.label1,
                )
                Text(
                    text = if (state.proactiveEnabled) {
                        stringResource(
                            R.string.companion_proactive_gates,
                            state.quietStartHour,
                            state.quietEndHour,
                            state.dailyBudget,
                            state.minIntervalHours,
                        )
                    } else {
                        stringResource(R.string.companion_proactive_off_summary)
                    },
                    style = LumenType.Footnote,
                    color = colors.label2,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            TextButton(
                text = stringResource(R.string.companion_proactive_open),
                onClick = { onAction(CompanionRelationshipAction.OpenProactiveSettings) },
                minHeight = 30.dp,
            )
        }
    }
}

@Composable
private fun AnniversaryCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = Lumen.colors
    LumenPageSection(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_anniversaries),
                style = LumenType.Body1,
                fontWeight = FontWeight.Medium,
                color = colors.label1,
            )
            state.anniversaries.forEach { anniversary ->
                Text(
                    text = "• ${anniversary.month.toString().padStart(2, '0')}-" +
                        "${anniversary.day.toString().padStart(2, '0')} ${anniversary.label}",
                    style = LumenType.Footnote,
                    color = colors.label2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LumenTextField(
                    value = state.draftLabel,
                    onValueChange = { onAction(CompanionRelationshipAction.AnniversaryLabelChanged(it)) },
                    placeholder = stringResource(R.string.companion_relationship_anniversaries),
                    modifier = Modifier.fillMaxWidth(),
                )
                LumenTextField(
                    value = state.draftDate,
                    onValueChange = { onAction(CompanionRelationshipAction.AnniversaryDateChanged(it)) },
                    placeholder = stringResource(R.string.companion_relationship_anniversary_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.companion_relationship_add),
                    onClick = { onAction(CompanionRelationshipAction.AddAnniversary) },
                    minHeight = 30.dp,
                )
            }
            Text(
                text = stringResource(R.string.companion_relationship_anniversary_hint),
                style = LumenType.Footnote,
                color = colors.label2,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun RelationshipChangesCard(state: CompanionRelationshipUiState) {
    if (state.relationshipChanges.isEmpty()) return
    val colors = Lumen.colors
    LumenPageSection(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_changes),
                style = LumenType.Body1,
                fontWeight = FontWeight.Medium,
                color = colors.label1,
            )
            state.relationshipChanges.forEach { change ->
                Text(
                    text = "• $change",
                    style = LumenType.Footnote,
                    color = colors.label2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun EditableRow(label: String, value: String, onChange: (String) -> Unit) {
    LumenTextField(
        value = value,
        onValueChange = onChange,
        placeholder = label,
        modifier = Modifier.padding(top = 8.dp),
    )
}
