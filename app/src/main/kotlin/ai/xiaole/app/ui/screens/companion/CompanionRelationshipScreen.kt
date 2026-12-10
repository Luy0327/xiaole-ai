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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.components.GlassSpinnerPreference
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    ) { innerPadding, _, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileCard(state, onAction)
            ProactiveSettingsCard(state, onAction)
            AnniversaryCard(state, onAction)
            RelationshipChangesCard(state)
            ContactsCard(state, onAction)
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
private fun ProfileCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = state.ownerLabel.ifBlank { stringResource(R.string.companion_life_default_role) },
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.companion_relationship_owner),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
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

@Composable
private fun ProactiveSettingsCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.companion_proactive_settings),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.companion_proactive_enabled),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Switch(
                    checked = state.proactiveEnabled,
                    onCheckedChange = {
                        onAction(CompanionRelationshipAction.ToggleProactive(it))
                    },
                )
            }
            if (state.proactiveEnabled) {
                Text(
                    text = stringResource(R.string.companion_proactive_intensity),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        R.string.companion_proactive_low,
                        R.string.companion_proactive_standard,
                        R.string.companion_proactive_high,
                    ).forEachIndexed { index, label ->
                        TextButton(
                            text = stringResource(label),
                            onClick = {
                                onAction(CompanionRelationshipAction.ProactiveIntensityChanged(index))
                            },
                            enabled = state.proactiveIntensity != index,
                            minHeight = 30.dp,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.companion_proactive_intensity_hint),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                )
                Text(
                    text = stringResource(
                        R.string.companion_proactive_gates,
                        state.quietStartHour,
                        state.quietEndHour,
                        state.dailyBudget,
                        state.minIntervalHours,
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
                HourSpinnerRow(
                    state = state,
                    onAction = onAction,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.companion_proactive_in_app),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.inAppDelivery,
                        onCheckedChange = {
                            onAction(CompanionRelationshipAction.ToggleInAppDelivery(it))
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.companion_proactive_voice),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.voiceDelivery,
                        onCheckedChange = {
                            onAction(CompanionRelationshipAction.ToggleVoiceDelivery(it))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AnniversaryCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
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
                Text(
                    text = "• ${anniversary.month.toString().padStart(2, '0')}-" +
                        "${anniversary.day.toString().padStart(2, '0')} ${anniversary.label}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicTextField(
                    state = rememberDraftTextFieldState(state.draftLabel) {
                        onAction(CompanionRelationshipAction.AnniversaryLabelChanged(it))
                    },
                    textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f),
                )
                BasicTextField(
                    state = rememberDraftTextFieldState(state.draftDate) {
                        onAction(CompanionRelationshipAction.AnniversaryDateChanged(it))
                    },
                    textStyle = MiuixTheme.textStyles.footnote1.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(0.4f),
                )
                TextButton(
                    text = stringResource(R.string.companion_relationship_add),
                    onClick = { onAction(CompanionRelationshipAction.AddAnniversary) },
                    minHeight = 30.dp,
                )
            }
            Text(
                text = stringResource(R.string.companion_relationship_anniversary_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun RelationshipChangesCard(state: CompanionRelationshipUiState) {
    if (state.relationshipChanges.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_changes),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            state.relationshipChanges.forEach { change ->
                Text(
                    text = "• $change",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun HourSpinnerRow(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val hourItems = remember {
        (0..23).map { hour ->
            top.yukonga.miuix.kmp.basic.DropdownItem(
                text = String.format(java.util.Locale.ROOT, "%02d:00", hour),
            )
        }
    }
    Text(
        text = stringResource(R.string.companion_proactive_quiet_hours),
        style = MiuixTheme.textStyles.footnote2,
        color = colors.primary,
        modifier = Modifier.padding(top = 10.dp),
    )
    GlassSpinnerPreference(
        title = stringResource(R.string.companion_proactive_quiet_start),
        items = hourItems,
        selectedIndex = state.quietStartHour.coerceIn(0, 23),
        onSelectedIndexChange = { hour ->
            onAction(CompanionRelationshipAction.QuietStartChanged(hour))
        },
    )
    GlassSpinnerPreference(
        title = stringResource(R.string.companion_proactive_quiet_end),
        items = hourItems,
        selectedIndex = state.quietEndHour.coerceIn(0, 23),
        onSelectedIndexChange = { hour ->
            onAction(CompanionRelationshipAction.QuietEndChanged(hour))
        },
    )
}

@Composable
private fun ContactsCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_relationship_recent_contacts),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            if (state.recentContacts.isEmpty()) {
                Text(
                    text = stringResource(R.string.companion_relationship_empty_contacts),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                state.recentContacts.forEach { contact ->
                    Text(
                        text = "• $contact",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            TextButton(
                text = stringResource(
                    if (state.isSending) R.string.companion_proactive_sending
                    else R.string.companion_proactive_send_test,
                ),
                onClick = { onAction(CompanionRelationshipAction.SendProactive) },
                enabled = !state.isSending,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun EditableRow(label: String, value: String, onChange: (String) -> Unit) {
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
