package ai.xiaole.app.ui.screens.imagegen

import androidx.compose.material.icons.rounded.ErrorOutline
import ai.xiaole.app.ui.design.LumenEmptyCard
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.agent.imagegen.ImageGenModelCapability
import ai.xiaole.app.data.model.GeminiEndpointMode
import ai.xiaole.app.data.model.ImageGenAspectRatio
import ai.xiaole.app.data.model.ImageGenBackend
import ai.xiaole.app.data.model.ImageGenModelPresets
import ai.xiaole.app.data.model.ImageGenSettings
import ai.xiaole.app.data.model.SpeechRegion
import ai.xiaole.app.ui.components.LocalChatImagePreviewer
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.SecureTextField
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.chat.rememberChatImageBitmap
import ai.xiaole.app.ui.components.rememberDraftTextFieldState
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenPageSection
import ai.xiaole.app.ui.design.LumenRadius
import ai.xiaole.app.ui.design.LumenSectionLabel
import ai.xiaole.app.ui.design.LumenSettingRow
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenSwitch
import ai.xiaole.app.ui.design.LumenType
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import ai.xiaole.app.ui.components.OutlinedFormField
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
internal fun ImageGenSettingsScreen(
    onBack: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ImageGenSettingsStore(context, scope) }
    val previewer = LocalChatImagePreviewer.current

    LaunchedEffect(Unit) {
        store.refreshGalleryStats()
    }
    DisposableEffect(store) {
        onDispose { store.cancelActiveTest() }
    }

    val settings = store.settings
    val backend = settings.backend
    var apiKeyVisible by remember(backend) { mutableStateOf(false) }
    val backendList = ImageGenBackend.entries
    val ratioList = ImageGenAspectRatio.entries
    val presets = ImageGenModelPresets.forBackend(backend)
    val linkedOptions = store.linkedProviders[backend].orEmpty()
    val resolvedLink = store.resolvedLinkedProvider(backend)

    val currentLinkId = store.currentLinkId(backend)
    val currentApiKey = store.currentApiKey(backend)
    val usingLinkedProvider = resolvedLink != null && resolvedLink.hasApiKey && currentApiKey.isBlank()

    val linkChoiceIds = remember(linkedOptions, backend) {
        buildList {
            if (backend != ImageGenBackend.DOUBAO) add("")
            linkedOptions.forEach { add(it.id) }
            add(ImageGenSettings.STANDALONE_LINK_ID)
        }
    }
    val linkChoiceLabels = buildList {
        if (backend != ImageGenBackend.DOUBAO) add(stringResource(R.string.imagegen_link_auto_match))
        linkedOptions.forEach { opt ->
            add(
                if (opt.hasApiKey) {
                    opt.name
                } else {
                    stringResource(R.string.imagegen_link_provider_no_key, opt.name)
                },
            )
        }
        add(stringResource(R.string.imagegen_link_standalone))
    }
    val selectedLinkIndex = linkChoiceIds.indexOf(currentLinkId).let { if (it >= 0) it else 0 }

    val onSelectLink: (Int) -> Unit = { idx ->
        val id = linkChoiceIds.getOrElse(idx) { ImageGenSettings.STANDALONE_LINK_ID }
        // 切换回关联服务商时清掉独立 Key 避免覆盖关联状态；切到独立模式保留已填 Key。
        if (id != ImageGenSettings.STANDALONE_LINK_ID) {
            val c = store.credentials
            store.editCredentials(
                when (backend) {
                    ImageGenBackend.GEMINI -> c.copy(geminiApiKey = "")
                    ImageGenBackend.OPENAI_COMPATIBLE -> c.copy(openAiApiKey = "")
                    ImageGenBackend.XAI -> c.copy(xaiApiKey = "")
                    ImageGenBackend.DOUBAO -> c.copy(doubaoApiKey = "")
                    ImageGenBackend.QWEN -> c.copy(qwenApiKey = "")
                    ImageGenBackend.SILICONFLOW -> c.copy(siliconFlowApiKey = "")
                },
            )
        }
        when (backend) {
            ImageGenBackend.GEMINI -> store.edit(settings.copy(gemini = settings.gemini.copy(linkedProviderId = id)))
            ImageGenBackend.OPENAI_COMPATIBLE -> store.edit(settings.copy(openAi = settings.openAi.copy(linkedProviderId = id)))
            ImageGenBackend.XAI -> store.edit(settings.copy(xai = settings.xai.copy(linkedProviderId = id)))
            ImageGenBackend.DOUBAO -> store.edit(settings.copy(doubao = settings.doubao.copy(linkedProviderId = id)))
            ImageGenBackend.QWEN -> store.edit(settings.copy(qwen = settings.qwen.copy(linkedProviderId = id)))
            ImageGenBackend.SILICONFLOW -> store.edit(settings.copy(siliconFlow = settings.siliconFlow.copy(linkedProviderId = id)))
        }
    }

    val currentModel = when (backend) {
        ImageGenBackend.GEMINI -> settings.gemini.model
        ImageGenBackend.OPENAI_COMPATIBLE -> settings.openAi.model
        ImageGenBackend.XAI -> settings.xai.model
        ImageGenBackend.DOUBAO -> settings.doubao.model
        ImageGenBackend.QWEN -> settings.qwen.model
        ImageGenBackend.SILICONFLOW -> settings.siliconFlow.model
    }
    val effectiveBaseUrlForCapability = when {
        usingLinkedProvider -> resolvedLink.baseUrl
        backend == ImageGenBackend.OPENAI_COMPATIBLE -> settings.openAi.baseUrl
        else -> ""
    }
    val capability = remember(backend, currentModel, effectiveBaseUrlForCapability) {
        ImageGenModelCapability.resolve(backend, currentModel, effectiveBaseUrlForCapability)
    }
    val supportedResolutions = capability.supportedResolutions
    val effectiveResolution = capability.clampResolution(settings.defaultResolution)
    val resolutionOptionLabels = if (capability.resolutionIsQualityTier) {
        supportedResolutions.map { res ->
            when (res) {
                ai.xiaole.app.data.model.ImageGenResolution.R_1K ->
                    stringResource(R.string.imagegen_quality_standard_auto)
                else ->
                    stringResource(R.string.imagegen_quality_high)
            }
        }
    } else {
        supportedResolutions.map { stringResource(it.displayLabelRes) }
    }

    val onModelChange: (String) -> Unit = { value ->
        val nextCap = ImageGenModelCapability.resolve(backend, value, effectiveBaseUrlForCapability)
        val clampedRes = nextCap.clampResolution(settings.defaultResolution)
        val updated = when (backend) {
            ImageGenBackend.GEMINI -> settings.copy(gemini = settings.gemini.copy(model = value))
            ImageGenBackend.OPENAI_COMPATIBLE -> settings.copy(openAi = settings.openAi.copy(model = value))
            ImageGenBackend.XAI -> settings.copy(xai = settings.xai.copy(model = value))
            ImageGenBackend.DOUBAO -> settings.copy(doubao = settings.doubao.copy(model = value))
            ImageGenBackend.QWEN -> settings.copy(qwen = settings.qwen.copy(model = value))
            ImageGenBackend.SILICONFLOW -> settings.copy(siliconFlow = settings.siliconFlow.copy(model = value))
        }.copy(defaultResolution = clampedRes)
        store.edit(updated)
    }

    val onApiKeyChange: (String) -> Unit = { value ->
        val c = store.credentials
        store.editCredentials(
            when (backend) {
                ImageGenBackend.GEMINI -> c.copy(geminiApiKey = value)
                ImageGenBackend.OPENAI_COMPATIBLE -> c.copy(openAiApiKey = value)
                ImageGenBackend.XAI -> c.copy(xaiApiKey = value)
                ImageGenBackend.DOUBAO -> c.copy(doubaoApiKey = value)
                ImageGenBackend.QWEN -> c.copy(qwenApiKey = value)
                ImageGenBackend.SILICONFLOW -> c.copy(siliconFlowApiKey = value)
            },
        )
    }

    val modelField = key(backend) { rememberDraftTextFieldState(currentModel, onModelChange) }
    val apiKeyField = key(backend) { rememberDraftTextFieldState(currentApiKey, onApiKeyChange) }

    val presetLabels = presets.map { preset ->
        val label = preset.labelRes?.let { stringResource(it) } ?: preset.rawLabel
        "$label (${preset.id})"
    } + stringResource(R.string.imagegen_preset_custom_model)
    val selectedPresetIndex = remember(presets, currentModel) {
        presets.indexOfFirst { it.id == currentModel.trim() }.let { if (it >= 0) it else presets.size }
    }
    val onSelectPreset: (Int) -> Unit = { idx ->
        presets.getOrNull(idx)?.let { onModelChange(it.id) }
    }

    val gallerySummary = if (store.galleryCount > 0) {
        pluralStringResource(
            R.plurals.imagegen_gallery_summary_count,
            store.galleryCount,
            store.galleryCount,
            formatImageStorageSize(store.galleryBytes),
        )
    } else {
        stringResource(R.string.imagegen_gallery_summary_empty)
    }

    ScaffoldPage(
        title = stringResource(R.string.image_gen_settings_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (store.loading) {
            item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator()
                }
            }
            return@ScaffoldPage
        }
        if (store.loadFailed) {
            item(key = "load_failed") {
                LumenEmptyCard(
                    title = store.errorMessage ?: stringResource(R.string.imagegen_load_failed),
                    icon = Icons.Rounded.ErrorOutline,
                    action = { TextButton(text = stringResource(R.string.action_retry), onClick = store::reload) },
                )
            }
            return@ScaffoldPage
        }

        item(key = "enable_card") {
            LumenPageSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(top = LumenSpace.X8, bottom = LumenSpace.X12),
                contentPadding = 0.dp,
            ) {
                LumenSettingRow(
                    title = stringResource(R.string.imagegen_enable_title),
                    summary = stringResource(R.string.imagegen_enable_summary),
                    trailing = {
                        LumenSwitch(
                            checked = settings.enabled,
                            onCheckedChange = { store.edit(settings.copy(enabled = it)) },
                        )
                    },
                )
            }
        }

        item(key = "backend_section") {
            LumenSectionLabel(stringResource(R.string.imagegen_section_service))
            LumenPageSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
                contentPadding = 0.dp,
            ) {
                GlassDropdownPreference(
                    title = stringResource(R.string.imagegen_provider_channel),
                    items = backendList.map { it.displayName() },
                    selectedIndex = backendList.indexOf(backend).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val nextBackend = backendList[idx]
                        val nextModel = when (nextBackend) {
                            ImageGenBackend.GEMINI -> settings.gemini.model
                            ImageGenBackend.OPENAI_COMPATIBLE -> settings.openAi.model
                            ImageGenBackend.XAI -> settings.xai.model
                            ImageGenBackend.DOUBAO -> settings.doubao.model
                            ImageGenBackend.QWEN -> settings.qwen.model
                            ImageGenBackend.SILICONFLOW -> settings.siliconFlow.model
                        }
                        val nextCap = ImageGenModelCapability.resolve(nextBackend, nextModel)
                        store.edit(
                            settings.copy(
                                backend = nextBackend,
                                defaultResolution = nextCap.clampResolution(settings.defaultResolution),
                            ),
                        )
                    },
                    backdrop = currentGlassOverlayBackdrop(),
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.imagegen_credential_source),
                    items = linkChoiceLabels,
                    selectedIndex = selectedLinkIndex,
                    onSelectedIndexChange = onSelectLink,
                    backdrop = currentGlassOverlayBackdrop(),
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.imagegen_model_presets),
                    items = presetLabels,
                    selectedIndex = selectedPresetIndex,
                    onSelectedIndexChange = onSelectPreset,
                    backdrop = currentGlassOverlayBackdrop(),
                )
            }
            if (usingLinkedProvider) {
                Text(
                    text = stringResource(R.string.imagegen_linked_provider_footer, resolvedLink.name),
                    style = LumenType.Footnote.copy(color = Lumen.colors.statusContent.done),
                    modifier = Modifier
                        .padding(horizontal = LumenSpace.X20)
                        .padding(bottom = LumenSpace.X12),
                )
            }
            capability.deprecationNotice?.let { notice ->
                Text(
                    text = notice,
                    style = LumenType.Footnote.copy(color = Lumen.colors.statusContent.waiting),
                    modifier = Modifier
                        .padding(horizontal = LumenSpace.X20)
                        .padding(bottom = LumenSpace.X12),
                )
            }
        }

        item(key = "connection_section") {
            LumenSectionLabel(stringResource(R.string.imagegen_section_connection))
            LumenPageSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
                contentPadding = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X12),
                    verticalArrangement = Arrangement.spacedBy(LumenSpace.X12),
                ) {
                    OutlinedFormField(
                        state = modelField,
                        label = stringResource(
                            if (backend == ImageGenBackend.DOUBAO) {
                                R.string.imagegen_field_model_or_endpoint_id
                            } else {
                                R.string.imagegen_field_model_id
                            },
                        ),
                    )

                    if (!usingLinkedProvider) {
                        when (backend) {
                            ImageGenBackend.GEMINI -> {
                                val endpointModes = listOf(GeminiEndpointMode.AI_STUDIO, GeminiEndpointMode.VERTEX_AI)
                                val endpointLabels = listOf(
                                    stringResource(R.string.imagegen_gemini_endpoint_ai_studio),
                                    stringResource(R.string.imagegen_gemini_endpoint_vertex),
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.imagegen_gemini_platform),
                                    items = endpointLabels,
                                    selectedIndex = endpointModes.indexOf(
                                        GeminiEndpointMode.normalize(settings.gemini.endpointMode),
                                    ).coerceAtLeast(0),
                                    onSelectedIndexChange = { idx ->
                                        store.edit(settings.copy(gemini = settings.gemini.copy(endpointMode = endpointModes[idx])))
                                    },
                                    backdrop = currentGlassOverlayBackdrop(),
                                )
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.gemini.baseUrl) {
                                        store.edit(settings.copy(gemini = settings.gemini.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_base_url_optional),
                                )
                                if (GeminiEndpointMode.normalize(settings.gemini.endpointMode) == GeminiEndpointMode.VERTEX_AI) {
                                    OutlinedFormField(
                                        state = rememberDraftTextFieldState(settings.gemini.vertexProject) {
                                            store.edit(settings.copy(gemini = settings.gemini.copy(vertexProject = it)))
                                        },
                                        label = stringResource(R.string.imagegen_field_vertex_project),
                                    )
                                    OutlinedFormField(
                                        state = rememberDraftTextFieldState(settings.gemini.vertexLocation) {
                                            store.edit(settings.copy(gemini = settings.gemini.copy(vertexLocation = it)))
                                        },
                                        label = stringResource(R.string.imagegen_field_vertex_location_default),
                                    )
                                }
                            }

                            ImageGenBackend.OPENAI_COMPATIBLE -> {
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.openAi.baseUrl) {
                                        store.edit(settings.copy(openAi = settings.openAi.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_openai_base_url),
                                )
                            }

                            ImageGenBackend.XAI -> {
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.xai.baseUrl) {
                                        store.edit(settings.copy(xai = settings.xai.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_xai_base_url),
                                )
                            }

                            ImageGenBackend.DOUBAO -> {
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.doubao.baseUrl) {
                                        store.edit(settings.copy(doubao = settings.doubao.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_doubao_base_url),
                                )
                            }

                            ImageGenBackend.QWEN -> {
                                val regions = listOf(SpeechRegion.BEIJING, SpeechRegion.SINGAPORE)
                                val regionLabels = listOf(
                                    stringResource(R.string.imagegen_qwen_region_beijing),
                                    stringResource(R.string.imagegen_qwen_region_singapore),
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.imagegen_qwen_region),
                                    items = regionLabels,
                                    selectedIndex = regions.indexOf(settings.qwen.region).coerceAtLeast(0),
                                    onSelectedIndexChange = { idx ->
                                        store.edit(settings.copy(qwen = settings.qwen.copy(region = regions[idx])))
                                    },
                                    backdrop = currentGlassOverlayBackdrop(),
                                )
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.qwen.baseUrl) {
                                        store.edit(settings.copy(qwen = settings.qwen.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_qwen_base_url),
                                )
                            }

                            ImageGenBackend.SILICONFLOW -> {
                                OutlinedFormField(
                                    state = rememberDraftTextFieldState(settings.siliconFlow.baseUrl) {
                                        store.edit(settings.copy(siliconFlow = settings.siliconFlow.copy(baseUrl = it)))
                                    },
                                    label = stringResource(R.string.imagegen_field_siliconflow_base_url),
                                )
                            }
                        }

                        SecureTextField(
                            state = apiKeyField,
                            label = stringResource(R.string.imagegen_field_api_key),
                            visible = apiKeyVisible,
                            trailingIcon = {
                                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                    Icon(
                                        imageVector = if (apiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = stringResource(R.string.imagegen_toggle_api_key_visibility),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "defaults_section") {
            LumenSectionLabel(stringResource(R.string.imagegen_section_defaults))
            LumenPageSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
                contentPadding = 0.dp,
            ) {
                GlassDropdownPreference(
                    title = stringResource(R.string.imagegen_default_aspect_ratio),
                    items = ratioList.map { stringResource(it.displayLabelRes) },
                    selectedIndex = ratioList.indexOf(settings.defaultAspectRatio).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        store.edit(settings.copy(defaultAspectRatio = ratioList[idx]))
                    },
                    backdrop = currentGlassOverlayBackdrop(),
                )
                if (supportedResolutions.size > 1) {
                    GlassDropdownPreference(
                        title = stringResource(
                            if (capability.resolutionIsQualityTier) {
                                R.string.imagegen_default_quality_tier
                            } else {
                                R.string.imagegen_default_resolution
                            },
                        ),
                        items = resolutionOptionLabels,
                        selectedIndex = supportedResolutions.indexOf(effectiveResolution).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            store.edit(settings.copy(defaultResolution = supportedResolutions[idx]))
                        },
                        backdrop = currentGlassOverlayBackdrop(),
                    )
                }
                if (backend == ImageGenBackend.DOUBAO) {
                    LumenSettingRow(
                        title = stringResource(R.string.imagegen_doubao_watermark_title),
                        summary = stringResource(R.string.imagegen_doubao_watermark_summary),
                        trailing = {
                            LumenSwitch(
                                checked = settings.doubao.watermark,
                                onCheckedChange = {
                                    store.edit(settings.copy(doubao = settings.doubao.copy(watermark = it)))
                                },
                            )
                        },
                    )
                }
                if (backend == ImageGenBackend.QWEN) {
                    LumenSettingRow(
                        title = stringResource(R.string.imagegen_qwen_prompt_extend_title),
                        summary = stringResource(R.string.imagegen_qwen_prompt_extend_summary),
                        trailing = {
                            LumenSwitch(
                                checked = settings.qwen.promptExtend,
                                onCheckedChange = {
                                    store.edit(settings.copy(qwen = settings.qwen.copy(promptExtend = it)))
                                },
                            )
                        },
                    )
                    LumenSettingRow(
                        title = stringResource(R.string.imagegen_qwen_watermark_title),
                        trailing = {
                            LumenSwitch(
                                checked = settings.qwen.watermark,
                                onCheckedChange = {
                                    store.edit(settings.copy(qwen = settings.qwen.copy(watermark = it)))
                                },
                            )
                        },
                    )
                }
            }
        }

        item(key = "feedback_and_actions") {
            ImageGenFeedbackBlock(
                store = store,
                onPreviewTestImage = { path -> previewer?.open(listOf(path)) },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
                horizontalArrangement = Arrangement.spacedBy(LumenSpace.X12),
            ) {
                TextButton(
                    text = stringResource(
                        if (store.testing) R.string.imagegen_action_testing else R.string.imagegen_action_test,
                    ),
                    onClick = store::testGenerate,
                    enabled = !store.testing && !store.saving,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(
                        if (store.saving) R.string.imagegen_action_saving else R.string.imagegen_action_save_config,
                    ),
                    onClick = store::save,
                    enabled = !store.saving && !store.testing,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "gallery_section") {
            LumenSectionLabel(stringResource(R.string.imagegen_section_local_images))
            LumenPageSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpace.X12)
                    .padding(bottom = LumenSpace.X12),
                contentPadding = 0.dp,
            ) {
                LumenSettingRow(
                    title = stringResource(R.string.imagegen_open_gallery),
                    summary = gallerySummary,
                    onClick = onOpenGallery,
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = Lumen.colors.label3,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ImageGenFeedbackBlock(
    store: ImageGenSettingsStore,
    onPreviewTestImage: (String) -> Unit,
) {
    val colors = Lumen.colors
    val error = store.errorMessage
    val status = store.statusMessage
    val previewRecord = store.testPreviewRecord
    if (error == null && status == null && previewRecord == null) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
        verticalArrangement = Arrangement.spacedBy(LumenSpace.X8),
    ) {
        if (!error.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LumenRadius.S))
                    .background(colors.status.error.copy(alpha = 0.12f))
                    .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            ) {
                Text(text = error, style = LumenType.Footnote.copy(color = colors.statusContent.error))
            }
        }
        if (!status.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LumenRadius.S))
                    .background(colors.status.done.copy(alpha = 0.12f))
                    .padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            ) {
                Text(text = status, style = LumenType.Footnote.copy(color = colors.statusContent.done))
            }
        }
        if (previewRecord != null) {
            val bitmap = rememberChatImageBitmap(previewRecord.filePath, maxDimensionPx = 800)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LumenRadius.M))
                    .background(colors.surfaceSolid)
                    .clickable { onPreviewTestImage(previewRecord.filePath) }
                    .padding(LumenSpace.X12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LumenSpace.X12),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(LumenRadius.S))
                        .background(colors.fill1),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = stringResource(R.string.imagegen_test_preview_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.statusContent.info,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(LumenSpace.X2)) {
                    Text(
                        text = stringResource(R.string.imagegen_test_preview_title),
                        fontWeight = FontWeight.Medium,
                        style = LumenType.Subhead.copy(color = colors.label1),
                    )
                    Text(
                        text = "${previewRecord.model} · ${previewRecord.width}×${previewRecord.height}",
                        style = LumenType.Footnote.copy(color = colors.label2),
                    )
                }
            }
        }
    }
}
