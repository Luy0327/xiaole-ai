package io.github.luy.xiaoleai.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.repository.AgentPrivacySettingsRepository
import io.github.luy.xiaoleai.data.repository.ProviderRepository
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.settingsGroup
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 隐私对话可用的服务商范围；未选择任何服务商时不限制。 */
@Composable
internal fun PrivacyModelsScreen(onBack: () -> Unit) {
    val allowed by AgentPrivacySettingsRepository.state.collectAsStateWithLifecycle()
    val providers by remember { ProviderRepository.providersFlow() }
        .collectAsStateWithLifecycle(initialValue = ProviderRepository.cachedProviders())

    ScaffoldPage(
        title = stringResource(R.string.maple_privacy_models_title),
        onBack = onBack,
    ) {
        item(key = "privacy_models_note") {
            Text(
                text = stringResource(R.string.maple_privacy_models_note),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(
                    horizontal = MapleDimens.PageHorizontal,
                    vertical = MapleDimens.PageTopSpacing,
                ),
            )
        }
        when {
            providers.isEmpty() -> item(key = "privacy_models_empty") {
                ListEmptyState(
                    title = stringResource(R.string.maple_privacy_models_empty_title),
                    summary = stringResource(R.string.maple_privacy_models_empty_summary),
                )
            }
            else -> settingsGroup(key = "privacy_providers", titleRes = R.string.maple_privacy_models_allowed_title) {
                providers.forEach { provider ->
                    SwitchPreference(
                        title = provider.name,
                        summary = stringResource(R.string.maple_privacy_models_provider_summary, provider.models.size),
                        checked = provider.id in allowed,
                        onCheckedChange = { checked ->
                            AgentPrivacySettingsRepository.setProviderAllowed(provider.id, checked)
                        },
                    )
                }
            }
        }
    }
}
