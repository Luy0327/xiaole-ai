package ai.xiaole.app.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AssistantOverlaySettings
import ai.xiaole.app.data.model.ConversationTitleSettings
import ai.xiaole.app.data.model.ReasoningEffort
import ai.xiaole.app.data.model.enabledModel
import ai.xiaole.app.data.repository.ProviderRepository
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import ai.xiaole.app.ui.components.FooterHint
import ai.xiaole.app.ui.components.OptionalModelPickerContent
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 模型分配（改造方案 §1.3）：所有「跟随主模型或单独指定」的模型槽位集中在一页，
 * 共用一个模型选择面板。取代原 ConversationTitleSettings / AssistantOverlaySettings 两页。
 */
private enum class ModelSlot(
    @StringRes val group: Int,
    @StringRes val modelTitle: Int,
    @StringRes val follow: Int,
    @StringRes val followWithName: Int,
    @StringRes val followHint: Int,
    @StringRes val nullEffort: Int,
    @StringRes val note: Int,
) {
    ConversationTitle(
        group = R.string.conversation_title_settings_group,
        modelTitle = R.string.conversation_title_settings_model,
        follow = R.string.conversation_title_settings_follow_conversation,
        followWithName = R.string.conversation_title_settings_follow_conversation_with_name,
        followHint = R.string.conversation_title_settings_follow_conversation_hint,
        nullEffort = R.string.conversation_title_settings_reasoning_auto_minimal,
        note = R.string.conversation_title_settings_note,
    ),
    AssistantOverlay(
        group = R.string.assistant_overlay_settings_group,
        modelTitle = R.string.assistant_overlay_settings_model,
        follow = R.string.assistant_overlay_settings_follow_primary,
        followWithName = R.string.assistant_overlay_settings_follow_primary_with_name,
        followHint = R.string.assistant_overlay_settings_follow_primary_hint,
        nullEffort = R.string.assistant_overlay_settings_reasoning_follow_default,
        note = R.string.assistant_overlay_settings_note,
    ),
}

/** 槽位当前值：[enabled] 为 null 表示该槽位没有总开关。 */
private data class SlotValue(val modelId: String?, val reasoningEffort: String?, val enabled: Boolean?)

@Composable
internal fun ModelAssignmentScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryProviderId by RuntimeConfigRepository.selectedProviderIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val primaryModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val titleSettings by RuntimeConfigRepository.conversationTitleSettingsFlow()
        .collectAsStateWithLifecycle(initialValue = ConversationTitleSettings())
    val overlaySettings by RuntimeConfigRepository.assistantOverlaySettingsFlow()
        .collectAsStateWithLifecycle(initialValue = AssistantOverlaySettings())

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(XiaoleApp.serviceInstance)
    }

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val primaryModelName = pickerState.selectedModel?.displayName

    fun valueOf(slot: ModelSlot): SlotValue = when (slot) {
        ModelSlot.ConversationTitle ->
            SlotValue(titleSettings.modelId, titleSettings.reasoningEffort, titleSettings.enabled)
        ModelSlot.AssistantOverlay ->
            SlotValue(overlaySettings.modelId, overlaySettings.reasoningEffort, enabled = null)
    }

    fun customModel(modelId: String?) = modelId?.takeIf { it.isNotBlank() }?.let { providers.enabledModel(it) }

    /** 槽位指定模型（为空则主模型）支持的思考等级。 */
    fun effortsFor(modelId: String?): List<ReasoningEffort> {
        val target = customModel(modelId) ?: providers.enabledModel(primaryModelId)
        return target?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }?.selectableEfforts.orEmpty()
    }

    fun save(slot: ModelSlot, modelId: String?, reasoningEffort: String?, enabled: Boolean? = null) {
        scope.launch {
            when (slot) {
                ModelSlot.ConversationTitle -> RuntimeConfigRepository.setConversationTitleSettings(
                    titleSettings.copy(
                        modelId = modelId,
                        reasoningEffort = reasoningEffort,
                        enabled = enabled ?: titleSettings.enabled,
                    ),
                )
                ModelSlot.AssistantOverlay -> RuntimeConfigRepository.setAssistantOverlaySettings(
                    overlaySettings.copy(modelId = modelId, reasoningEffort = reasoningEffort),
                )
            }
        }
    }

    var sheetSlot by remember { mutableStateOf(ModelSlot.ConversationTitle) }
    var showSheet by remember { mutableStateOf(false) }

    ScaffoldPage(
        title = stringResource(R.string.model_assignment_title),
        onBack = onBack,
        overlay = {
            val slot = sheetSlot
            val value = valueOf(slot)
            GlassBottomSheet(
                show = showSheet,
                backdrop = currentGlassOverlayBackdrop(),
                progressiveBlur = false,
                title = stringResource(slot.modelTitle),
                onDismissRequest = { showSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) { _ ->
                OptionalModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = customModel(value.modelId)?.model?.id,
                    followTitle = stringResource(slot.follow),
                    followSubtitle = primaryModelName?.let { stringResource(slot.followWithName, it) }
                        ?: stringResource(slot.followHint),
                    onSelectModel = { modelId ->
                        showSheet = false
                        // 切换模型时，仅在新模型仍支持当前思考等级时保留它。
                        val current = ReasoningEffort.fromWireValue(value.reasoningEffort)
                        val keep = current != null && current in effortsFor(modelId)
                        save(slot, modelId, if (keep) current.wireValue else null)
                    },
                )
            }
        },
    ) {
        ModelSlot.entries.forEach { slot ->
            item(key = "slot_${slot.name}") {
                val value = valueOf(slot)
                val custom = customModel(value.modelId)
                ModelSlotCard(
                    slot = slot,
                    value = value,
                    summary = when {
                        custom != null -> "${custom.provider.name} / ${custom.model.displayName}"
                        !primaryModelName.isNullOrBlank() -> stringResource(slot.followWithName, primaryModelName)
                        else -> stringResource(slot.follow)
                    },
                    efforts = effortsFor(value.modelId),
                    onToggle = { save(slot, value.modelId, value.reasoningEffort, enabled = it) },
                    onOpenPicker = {
                        sheetSlot = slot
                        showSheet = true
                    },
                    onEffort = { save(slot, value.modelId, it?.wireValue) },
                )
            }
        }
    }
}

@Composable
private fun ModelSlotCard(
    slot: ModelSlot,
    value: SlotValue,
    summary: String,
    efforts: List<ReasoningEffort>,
    onToggle: (Boolean) -> Unit,
    onOpenPicker: () -> Unit,
    onEffort: (ReasoningEffort?) -> Unit,
) {
    val active = value.enabled != false
    val options = listOf<ReasoningEffort?>(null) + efforts
    val nullLabel = stringResource(slot.nullEffort)
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val labels = options.map { effort ->
        when (effort) {
            null -> nullLabel
            ReasoningEffort.DEFAULT -> providerDefaultLabel
            else -> effort.displayName
        }
    }
    val selected = options.indexOf(ReasoningEffort.fromWireValue(value.reasoningEffort)).takeIf { it >= 0 } ?: 0
    val effortTitle = stringResource(R.string.conversation_title_settings_reasoning_effort)

    SmallTitle(stringResource(slot.group))
    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        value.enabled?.let { enabled ->
            SwitchPreference(
                title = stringResource(R.string.conversation_title_settings_enabled),
                checked = enabled,
                onCheckedChange = onToggle,
            )
        }
        ArrowPreference(
            title = stringResource(slot.modelTitle),
            summary = summary,
            enabled = active,
            onClick = onOpenPicker,
        )
        if (options.size > 1) {
            GlassDropdownPreference(
                title = effortTitle,
                items = labels,
                selectedIndex = selected,
                backdrop = currentGlassOverlayBackdrop(),
                enabled = active,
                onSelectedIndexChange = { onEffort(options.getOrNull(it)) },
            )
        } else {
            BasicComponent(
                title = effortTitle,
                summary = stringResource(R.string.conversation_title_settings_reasoning_unsupported),
                enabled = false,
            )
        }
    }
    FooterHint(text = stringResource(slot.note))
}
