package io.github.luy.xiaoleai.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.behavior.AgentResourceBudget
import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.SteppedSliderPreference
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BehaviorModesScreen(onBack: () -> Unit) {
    val settings by AgentBehaviorSettingsRepository.state.collectAsStateWithLifecycle()

    ScaffoldPage(
        title = stringResource(R.string.maple_behavior_title),
        onBack = onBack,
    ) {
        settingsGroup(key = "behavior_mode", titleRes = R.string.maple_behavior_mode_title) {
            SteppedSliderPreference(
                title = stringResource(R.string.maple_behavior_mode_title),
                labels = listOf(
                    stringResource(R.string.maple_behavior_assistant),
                    stringResource(R.string.maple_behavior_partner),
                    stringResource(R.string.maple_behavior_autonomous),
                ),
                selectedIndex = settings.behaviorMode.ordinal,
                onSelectedIndexChange = { index ->
                    AgentBehaviorMode.entries.getOrNull(index)?.let(AgentBehaviorSettingsRepository::setBehaviorMode)
                },
                summary = when (settings.behaviorMode) {
                    AgentBehaviorMode.ASSISTANT -> stringResource(R.string.maple_behavior_assistant_summary)
                    AgentBehaviorMode.PARTNER -> stringResource(R.string.maple_behavior_partner_summary)
                    AgentBehaviorMode.AUTONOMOUS -> stringResource(R.string.maple_behavior_autonomous_summary)
                },
            )
        }
        settingsGroup(key = "resource_mode", titleRes = R.string.maple_resource_mode_title) {
            SteppedSliderPreference(
                title = stringResource(R.string.maple_resource_mode_title),
                labels = listOf(
                    stringResource(R.string.maple_resource_economy),
                    stringResource(R.string.maple_resource_daily),
                    stringResource(R.string.maple_resource_autonomous),
                ),
                selectedIndex = settings.resourceMode.ordinal,
                onSelectedIndexChange = { index ->
                    AgentResourceMode.entries.getOrNull(index)?.let(AgentBehaviorSettingsRepository::setResourceMode)
                },
                summary = stringResource(
                    when (settings.resourceMode) {
                        AgentResourceMode.ECONOMY -> R.string.maple_resource_economy_summary
                        AgentResourceMode.DAILY -> R.string.maple_resource_daily_summary
                        AgentResourceMode.AUTONOMOUS -> R.string.maple_resource_autonomous_summary
                    },
                ) + " " + AgentResourceBudget.maxModelRounds(settings.resourceMode)?.let { cap ->
                    stringResource(R.string.maple_resource_round_cap, cap)
                }.orEmpty().let { cap ->
                    cap.ifEmpty { stringResource(R.string.maple_resource_round_uncapped) }
                },
            )
        }
        item(key = "behavior_note") {
            Text(
                text = stringResource(R.string.maple_behavior_note),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.CardContentPadding,
                    vertical = MapleDimens.GroupSpacing,
                ),
            )
        }
    }
}
