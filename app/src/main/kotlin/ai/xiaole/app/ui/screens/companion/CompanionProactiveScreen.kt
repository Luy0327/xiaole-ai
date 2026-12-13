/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.screens.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import ai.xiaole.app.ui.layout.horizontalCutoutPadding
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.GlassSpinnerPreference
import ai.xiaole.app.ui.components.PageScaffold
import ai.xiaole.app.ui.design.LumenLegacySection
import ai.xiaole.app.ui.design.LumenChip
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 每日预算可选范围，与 CompanionProactiveSettingsRepository 的 coerceIn(1, 6) 保持一致。 */
private val BUDGET_RANGE = 1..6

/** 最小间隔（小时）可选范围，与 CompanionProactiveSettingsRepository 的 coerceIn(1, 24) 保持一致。 */
private val INTERVAL_RANGE = 1..24

/**
 * 主动联系独立页：总开关、频率预设、免打扰、每日预算、最小间隔、投递方式、最近联系与测试发送。
 * 与关系页共用 [CompanionRelationshipUiState] 和同一套动作，store 写入后立即重排闹钟。
 */
@Composable
internal fun CompanionProactiveScreen(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
    onRefresh: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }
    PageScaffold(
        title = stringResource(R.string.companion_proactive_settings),
        onBack = { onAction(CompanionRelationshipAction.NavigateBack) },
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
            SwitchCard(state, onAction)
            if (state.proactiveEnabled) {
                IntensityCard(state, onAction)
                GatesCard(state, onAction)
                DeliveryCard(state, onAction)
            }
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
private fun SwitchCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.companion_proactive_enabled),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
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
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Switch(
                checked = state.proactiveEnabled,
                onCheckedChange = { onAction(CompanionRelationshipAction.ToggleProactive(it)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntensityCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.companion_proactive_intensity),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.primary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    R.string.companion_proactive_low,
                    R.string.companion_proactive_standard,
                    R.string.companion_proactive_high,
                ).forEachIndexed { index, label ->
                    LumenChip(
                        text = stringResource(label),
                        selected = state.proactiveIntensity == index,
                        onClick = { onAction(CompanionRelationshipAction.ProactiveIntensityChanged(index)) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.companion_proactive_intensity_preset_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun GatesCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val hourItems = remember {
        (0..23).map { hour -> DropdownItem(text = String.format(java.util.Locale.ROOT, "%02d:00", hour)) }
    }
    val budgetLabels = BUDGET_RANGE.map { stringResource(R.string.companion_proactive_budget_item, it) }
    val budgetItems = remember(budgetLabels) { budgetLabels.map { DropdownItem(text = it) } }
    val intervalLabels = INTERVAL_RANGE.map { stringResource(R.string.companion_proactive_interval_item, it) }
    val intervalItems = remember(intervalLabels) { intervalLabels.map { DropdownItem(text = it) } }
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.companion_proactive_quiet_hours),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            GlassSpinnerPreference(
                title = stringResource(R.string.companion_proactive_quiet_start),
                items = hourItems,
                selectedIndex = state.quietStartHour.coerceIn(0, 23),
                onSelectedIndexChange = { onAction(CompanionRelationshipAction.QuietStartChanged(it)) },
            )
            GlassSpinnerPreference(
                title = stringResource(R.string.companion_proactive_quiet_end),
                items = hourItems,
                selectedIndex = state.quietEndHour.coerceIn(0, 23),
                onSelectedIndexChange = { onAction(CompanionRelationshipAction.QuietEndChanged(it)) },
            )
            GlassSpinnerPreference(
                title = stringResource(R.string.companion_proactive_budget),
                items = budgetItems,
                selectedIndex = state.dailyBudget.coerceIn(BUDGET_RANGE) - BUDGET_RANGE.first,
                onSelectedIndexChange = {
                    onAction(CompanionRelationshipAction.DailyBudgetChanged(BUDGET_RANGE.first + it))
                },
            )
            GlassSpinnerPreference(
                title = stringResource(R.string.companion_proactive_min_interval),
                items = intervalItems,
                selectedIndex = state.minIntervalHours.coerceIn(INTERVAL_RANGE) - INTERVAL_RANGE.first,
                onSelectedIndexChange = {
                    onAction(CompanionRelationshipAction.MinIntervalChanged(INTERVAL_RANGE.first + it))
                },
            )
        }
    }
}

@Composable
private fun DeliveryCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SwitchRow(
                label = stringResource(R.string.companion_proactive_in_app),
                checked = state.inAppDelivery,
                onChange = { onAction(CompanionRelationshipAction.ToggleInAppDelivery(it)) },
            )
            SwitchRow(
                label = stringResource(R.string.companion_proactive_voice),
                checked = state.voiceDelivery,
                onChange = { onAction(CompanionRelationshipAction.ToggleVoiceDelivery(it)) },
            )
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ContactsCard(
    state: CompanionRelationshipUiState,
    onAction: (CompanionRelationshipAction) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    LumenLegacySection(modifier = Modifier.fillMaxWidth()) {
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
