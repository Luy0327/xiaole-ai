package io.github.luy.xiaoleai.ui.screens.providers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.model.ProviderAuthModes
import io.github.luy.xiaoleai.data.model.ProviderSetting
import io.github.luy.xiaoleai.data.model.ProviderSourceTypes
import io.github.luy.xiaoleai.data.model.typeLabel
import io.github.luy.xiaoleai.data.provider.BuiltinProviders
import io.github.luy.xiaoleai.data.repository.ProviderRepository
import io.github.luy.xiaoleai.data.repository.RuntimeConfigRepository
import io.github.luy.xiaoleai.ui.components.DialogActions
import io.github.luy.xiaoleai.ui.components.ListEmptyState
import io.github.luy.xiaoleai.ui.components.PageDataKey
import io.github.luy.xiaoleai.ui.components.PreferenceGroupItem
import io.github.luy.xiaoleai.ui.components.ScaffoldPage
import io.github.luy.xiaoleai.ui.components.currentGlassOverlayBackdrop
import io.github.luy.xiaoleai.ui.components.isMapleProvider
import io.github.luy.xiaoleai.ui.components.maple.MapleDimens
import io.github.luy.xiaoleai.ui.components.maple.MapleInlineButton
import io.github.luy.xiaoleai.ui.components.maple.MapleLoadingState
import io.github.luy.xiaoleai.ui.components.maple.SettingsIcon
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateContentSize
import io.github.luy.xiaoleai.ui.components.maple.mapleAnimateItem
import io.github.luy.xiaoleai.ui.components.maple.rememberMapleHaptics
import io.github.luy.xiaoleai.ui.navigation.AppRoute
import io.github.luy.xiaoleai.ui.navigation.NewProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ModelProviderListScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val providersFlow = remember { ProviderRepository.providersFlow() }
    val selectedProviderIdFlow = remember { RuntimeConfigRepository.selectedProviderIdFlow() }
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialSelectedProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val providers by providersFlow.collectAsStateWithLifecycle(initialValue = initialProviders)
    val selectedProviderId by selectedProviderIdFlow.collectAsStateWithLifecycle(initialValue = initialSelectedProviderId)
    var searchQuery by remember { mutableStateOf("") }
    var showProviderList by remember { mutableStateOf(false) }
    var providerToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    var retainedProviderToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    if (providerToDelete != null) retainedProviderToDelete = providerToDelete

    val haptics = rememberMapleHaptics()
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val preparedProviders by produceState<Pair<Map<String, String>, List<ProviderSetting>>?>(
        null, PageDataKey(providers), resources, configuration, searchQuery,
    ) {
        value = withContext(Dispatchers.Default) {
            val names = providers.associate { provider ->
                val nameRes = if (isMapleProvider(provider.id)) {
                    R.string.maple_brand_service_name
                } else {
                    BuiltinProviders.defaultNameRes(provider.id, provider.name)
                }
                provider.id to (nameRes?.let { resources.getString(it) } ?: provider.name)
            }
            val query = searchQuery.trim()
            names to providers.filter { provider ->
                val localizedName = names[provider.id] ?: provider.name
                query.isBlank() ||
                    provider.name.contains(query, ignoreCase = true) ||
                    localizedName.contains(query, ignoreCase = true) ||
                    provider.baseUrl.contains(query, ignoreCase = true) ||
                    provider.typeLabel.contains(query, ignoreCase = true)
            }
        }
    }
    val displayNames = preparedProviders?.first.orEmpty()
    val filteredProviders = preparedProviders?.second.orEmpty()
    val currentProvider = providers.firstOrNull { it.id == selectedProviderId }
    val selectProvider: (ProviderSetting) -> Unit = { provider ->
        scope.launch {
            withContext(Dispatchers.IO) {
                RuntimeConfigRepository.setSelectedProviderId(provider.id)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            }
        }
    }

    val activeDeleteTarget = providerToDelete ?: retainedProviderToDelete
    val activeDeleteName = activeDeleteTarget?.let { target ->
        displayNames[target.id] ?: target.name
    }.orEmpty()
    val onConfirmDelete: () -> Unit = {
        scope.launch {
            activeDeleteTarget?.let { provider ->
                withContext(Dispatchers.IO) {
                    ProviderRepository.deleteProvider(provider.id)
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                }
            }
            providerToDelete = null
        }
    }

    ScaffoldPage(title = stringResource(R.string.ui_model_provider_e8c7f5), onBack = onBack) {
        item(key = "search") {
            InputField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSearch = {},
                expanded = false,
                onExpandedChange = {},
                label = stringResource(R.string.ui_search_provider_74e049),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MapleDimens.PageHorizontal)
                    .padding(top = 8.dp, bottom = 4.dp),
            )
        }

        item(key = "create_section") {
            ProviderSection(title = stringResource(R.string.ui_add_new_provider_74df54)) {
                ArrowPreference(
                    title = stringResource(R.string.catalog_i18n_title),
                    summary = stringResource(R.string.catalog_i18n_entry_summary),
                    startAction = {
                        SettingsIcon(
                            icon = Icons.Rounded.TravelExplore,
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    },
                    onClick = {
                        haptics.click()
                        onNavigate(AppRoute.CommunityCatalog)
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_added_openai_compatible_6bd471),
                    summary = stringResource(R.string.ui_support_chatgpt_deepseek_kimi_glm_qwen_etc_b31d02),
                    startAction = {
                        ProviderBrandIcon(ProviderSourceTypes.OPENAI)
                    },
                    onClick = {
                        haptics.click()
                        onNavigate(AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible))
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_new_anthropic_db6098),
                    summary = stringResource(R.string.ui_support_anthropic_claude_official_or_compatible_api_de3f80),
                    startAction = {
                        ProviderBrandIcon(ProviderSourceTypes.ANTHROPIC)
                    },
                    onClick = {
                        haptics.click()
                        onNavigate(AppRoute.ModelProviderNew(NewProviderType.Anthropic))
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.provider_i18n_add_gemini),
                    summary = stringResource(R.string.provider_i18n_add_gemini_summary),
                    startAction = { ProviderBrandIcon(ProviderSourceTypes.GEMINI) },
                    onClick = {
                        haptics.click()
                        onNavigate(AppRoute.ModelProviderNew(NewProviderType.Gemini))
                    },
                )
            }
        }

        item(key = "list_title", contentType = "section_title") {
            SmallTitle(
                text = pluralStringResource(R.plurals.provider_configured_count, providers.size, providers.size),
                modifier = mapleAnimateItem(),
            )
        }
        item(key = "provider_card", contentType = "provider_card") {
            ProviderSection(title = null, modifier = Modifier.mapleAnimateContentSize()) {
                when {
                    preparedProviders == null -> {
                        MapleLoadingState(text = stringResource(R.string.maple_state_loading))
                    }
                    providers.isEmpty() -> {
                        ListEmptyState(title = stringResource(R.string.provider_empty))
                    }
                    searchQuery.isBlank() -> {
                        ProviderCard(
                            provider = currentProvider,
                            displayName = currentProvider?.let { displayNames[it.id] ?: it.name },
                            providerCount = providers.size,
                            onClick = {
                                haptics.click()
                                if (currentProvider != null) {
                                    onNavigate(AppRoute.ModelProviderDetail(currentProvider.id))
                                } else {
                                    showProviderList = true
                                }
                            },
                            onLongClick = {
                                haptics.longPress()
                                showProviderList = true
                            },
                            onSwitch = {
                                haptics.click()
                                showProviderList = true
                            },
                        )
                    }
                    filteredProviders.isEmpty() -> {
                        ListEmptyState(title = stringResource(R.string.provider_no_matches))
                    }
                    else -> {
                        ProviderSearchResults(
                            providers = filteredProviders,
                            displayNames = displayNames,
                            selectedProviderId = selectedProviderId,
                            onOpen = { provider -> onNavigate(AppRoute.ModelProviderDetail(provider.id)) },
                            onDelete = { provider -> providerToDelete = provider },
                            onSelect = selectProvider,
                        )
                    }
                }
            }
        }

        item(key = "transfer_section") {
            ProviderTransferSection()
        }
    }

    GlassDialog(
        show = showProviderList,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.provider_list_title),
        onDismissRequest = { showProviderList = false },
    ) {
        if (providers.isEmpty()) {
            ListEmptyState(title = stringResource(R.string.provider_empty))
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                itemsIndexed(
                    items = providers,
                    key = { _, provider -> "dialog_provider:${provider.id}" },
                    contentType = { _, _ -> "dialog_provider" },
                ) { index, provider ->
                    PreferenceGroupItem(
                        isFirst = index == 0,
                        isLast = index == providers.lastIndex,
                        modifier = mapleAnimateItem(),
                    ) {
                        ProviderListItem(
                            provider = provider,
                            displayName = displayNames[provider.id] ?: provider.name,
                            isSelected = provider.id == selectedProviderId,
                            onOpen = {
                                showProviderList = false
                                onNavigate(AppRoute.ModelProviderDetail(provider.id))
                            },
                            onDelete = if (!provider.isBuiltIn) {
                                { providerToDelete = provider }
                            } else {
                                null
                            },
                            onSelect = { selectProvider(provider) },
                        )
                    }
                }
            }
        }
        GlassDialogButton(
            onClick = {
                haptics.click()
                showProviderList = false
            },
            role = GlassDialogButtonRole.Primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.action_close),
                style = MiuixTheme.textStyles.button,
            )
        }
    }

    GlassDialog(
        show = providerToDelete != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.ui_remove_provider_9f848f),
        summary = stringResource(R.string.provider_delete_summary, activeDeleteName),
        onDismissRequest = { providerToDelete = null },
        onDismissFinished = { if (providerToDelete == null) retainedProviderToDelete = null },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.ui_delete_3755f5),
            destructive = true,
            onCancel = { providerToDelete = null },
            onConfirm = onConfirmDelete,
        )
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderSetting?,
    displayName: String?,
    providerCount: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSwitch: () -> Unit,
) {
    BasicComponent(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        startAction = { provider?.let { ProviderIcon(it) } },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = displayName ?: stringResource(R.string.provider_none_selected),
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = if (provider != null) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (provider != null) {
                    TagChip(text = stringResource(R.string.ui_current_25e74d), tone = TagChipTone.Emphasized)
                }
            }
            MapleInlineButton(
                text = stringResource(R.string.provider_switch_action),
                onClick = onSwitch,
            )
        }
        Text(
            text = provider?.baseUrl ?: stringResource(R.string.provider_card_summary, providerCount),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = if (provider != null) {
                providerSubtitle(provider)
            } else {
                stringResource(R.string.provider_card_long_press_hint)
            },
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ProviderSearchResults(
    providers: List<ProviderSetting>,
    displayNames: Map<String, String>,
    selectedProviderId: String?,
    onOpen: (ProviderSetting) -> Unit,
    onDelete: ((ProviderSetting) -> Unit)?,
    onSelect: (ProviderSetting) -> Unit,
) {
    Column {
        providers.forEach { provider ->
            ProviderListItem(
                provider = provider,
                displayName = displayNames[provider.id] ?: provider.name,
                isSelected = provider.id == selectedProviderId,
                onOpen = { onOpen(provider) },
                onDelete = onDelete?.let { delete -> { delete(provider) } },
                onSelect = { onSelect(provider) },
            )
        }
    }
}

@Composable
private fun providerSubtitle(provider: ProviderSetting): String = listOfNotNull(
    provider.typeLabel,
    pluralStringResource(R.plurals.provider_models_count, provider.models.size, provider.models.size),
    stringResource(R.string.ui_built_in_09ceea).takeIf { provider.isBuiltIn },
    stringResource(R.string.ui_disabled_0fe5a9).takeIf { !provider.isEnabled },
    stringResource(R.string.maple_provider_key_missing).takeIf {
        provider.isEnabled && provider.authMode == ProviderAuthModes.API_KEY && provider.apiKey.isBlank()
    },
).joinToString(" · ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProviderListItem(
    provider: ProviderSetting,
    displayName: String,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?,
    onSelect: () -> Unit,
) {
    val opacity = if (provider.isEnabled) 1f else 0.6f
    val haptics = rememberMapleHaptics()

    BasicComponent(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    haptics.click()
                    onOpen()
                },
                onLongClick = onDelete?.let { delete ->
                    {
                        haptics.longPress()
                        delete()
                    }
                },
            )
            .graphicsLayer { alpha = opacity },
        startAction = { ProviderIcon(provider) },
        endActions = {
            Checkbox(
                state = ToggleableState(isSelected),
                onClick = if (provider.isEnabled) onSelect else null,
                enabled = provider.isEnabled,
            )
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = displayName,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isSelected) {
                TagChip(text = stringResource(R.string.ui_current_25e74d), tone = TagChipTone.Emphasized)
            }
        }
        Text(
            text = provider.baseUrl,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = providerSubtitle(provider),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
