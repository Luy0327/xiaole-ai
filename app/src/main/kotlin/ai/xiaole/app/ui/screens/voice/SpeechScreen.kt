package ai.xiaole.app.ui.screens.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.xiaole.app.R
import ai.xiaole.app.agent.voice.audio.validateSpeechSettings
import ai.xiaole.app.data.model.AsrProvider
import ai.xiaole.app.data.model.SpeechCredentialField
import ai.xiaole.app.data.model.SpeechSettings
import ai.xiaole.app.data.model.TtsProvider
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.components.SettingsTextField
import ai.xiaole.app.ui.components.SpeechLifecycle
import ai.xiaole.app.ui.components.StatusError
import ai.xiaole.app.ui.components.currentGlassOverlayBackdrop
import ai.xiaole.app.ui.components.rememberSpeechPermission
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 语音设置单页（改造方案 §2.3）：识别 · 朗读 · 助理三组共用一个 [SpeechSettingsStore]，一次保存。
 * 录音存储只服务文件式识别（QWEN_FILE），仅在该模式下出现在识别组内。
 */
@Composable
internal fun SpeechScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SpeechSettingsStore(context, scope) }
    SpeechLifecycle { store.stop() }
    val settings = store.settings

    ScaffoldPage(
        title = stringResource(R.string.speech_settings_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (!store.loaded) {
            item(key = "loading") { SpeechLoadingState(store.message, onRetry = store::reload) }
            return@ScaffoldPage
        }

        // ── 识别 ──
        item(key = "recognition_title") { SmallTitle(text = stringResource(R.string.speech_recognition_title)) }
        item(key = "recognition_enabled") {
            SpeechGroupCard {
                SwitchPreference(
                    title = stringResource(R.string.speech_recognition_enabled),
                    checked = settings.recognitionEnabled,
                    onCheckedChange = { store.edit(settings.copy(recognitionEnabled = it)) },
                )
            }
        }
        if (settings.recognitionEnabled) {
            item(key = "asr_service") { AsrServiceSection(store) }
            item(key = "asr_connection") { SpeechConnectionSection(store, synthesis = false) }
            if (settings.asr.usesQwenLanguage()) {
                item(key = "asr_language") {
                    SpeechGroupCard {
                        SpeechFieldColumn {
                            SettingsTextField(
                                label = stringResource(R.string.speech_language_hint),
                                value = settings.language,
                                onChange = { store.edit(settings.copy(language = it.trim())) },
                            )
                        }
                    }
                }
            }
            item(key = "asr_result") { SpeechResultSection(store) }
            if (settings.asr == AsrProvider.QWEN_FILE) {
                item(key = "oss") { RecordingStorageSection(store) }
            }
            item(key = "asr_test") { SpeechRecognitionTestSection(store) }
        } else {
            item(key = "recognition_disabled_note") {
                SpeechNote(stringResource(R.string.speech_recognition_disabled_note))
            }
        }

        // ── 朗读 ──
        item(key = "synthesis_title") { SmallTitle(text = stringResource(R.string.speech_synthesis_title)) }
        item(key = "tts_service") {
            SpeechGroupCard(title = stringResource(R.string.speech_group_service)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.speech_tts_service),
                    items = TtsProvider.entries.map { it.label() },
                    selectedIndex = settings.tts.ordinal,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        TtsProvider.entries.getOrNull(index)?.let { store.edit(settings.copy(tts = it)) }
                    },
                )
            }
        }
        if (settings.tts != TtsProvider.NONE) {
            item(key = "tts_connection") { SpeechConnectionSection(store, synthesis = true) }
            item(key = "tts_voice") { SpeechVoiceSection(store) }
            item(key = "tts_preview") { SpeechPreviewSection(store) }
        }

        // ── 助理 ──
        item(key = "assistant") {
            Column {
                SpeechGroupCard(title = stringResource(R.string.speech_group_assistant)) {
                    SwitchPreference(
                        title = stringResource(R.string.speech_auto_speak),
                        summary = stringResource(R.string.speech_auto_speak_summary),
                        checked = settings.autoSpeak,
                        enabled = settings.tts != TtsProvider.NONE,
                        onCheckedChange = { store.edit(settings.copy(autoSpeak = it)) },
                    )
                }
                SpeechNote(stringResource(R.string.speech_overview_note))
            }
        }

        item(key = "save") {
            SpeechSaveBlock(store) {
                validateSpeechSettings(store.settings, store.credentials, synthesis = false)
                if (store.settings.tts != TtsProvider.NONE) {
                    validateSpeechSettings(
                        store.settings,
                        store.credentials,
                        synthesis = true,
                        hasProviderDeepSeekKey = store.hasProviderDeepSeekKey,
                    )
                }
            }
        }
    }
}

private fun AsrProvider.usesQwenLanguage(): Boolean = when (this) {
    AsrProvider.QWEN_REALTIME, AsrProvider.QWEN_FLASH, AsrProvider.QWEN_FILE -> true
    AsrProvider.DOUBAO, AsrProvider.MIMO, AsrProvider.DEEPSEEK -> false
}

@Composable
private fun AsrServiceSection(store: SpeechSettingsStore) {
    val settings = store.settings
    val noteRes = when (settings.asr) {
        AsrProvider.QWEN_REALTIME, AsrProvider.DOUBAO -> R.string.speech_asr_note_streaming
        AsrProvider.QWEN_FLASH -> R.string.speech_asr_note_flash
        AsrProvider.QWEN_FILE -> R.string.speech_asr_note_file
        AsrProvider.MIMO -> R.string.speech_asr_note_mimo
        AsrProvider.DEEPSEEK -> R.string.speech_asr_note_deepseek
    }
    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_group_service)) {
            GlassDropdownPreference(
                title = stringResource(R.string.speech_service_and_model),
                items = AsrProvider.entries.map { it.label() },
                selectedIndex = settings.asr.ordinal,
                backdrop = currentGlassOverlayBackdrop(),
                onSelectedIndexChange = { index ->
                    AsrProvider.entries.getOrNull(index)?.let { store.edit(settings.copy(asr = it)) }
                },
            )
        }
        SpeechNote(stringResource(noteRes))
    }
}

/** 录音存储：文件式识别上传音频所需的对象存储。 */
@Composable
private fun RecordingStorageSection(store: SpeechSettingsStore) {
    val settings = store.settings
    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_oss_title)) {
            SpeechFieldColumn {
                SettingsTextField(
                    label = stringResource(R.string.speech_oss_region),
                    value = settings.oss.region,
                    onChange = { store.edit(settings.copy(oss = settings.oss.copy(region = it.trim()))) },
                )
                SettingsTextField(
                    label = "Endpoint",
                    value = settings.oss.endpoint,
                    onChange = { store.edit(settings.copy(oss = settings.oss.copy(endpoint = it.trim()))) },
                )
                SettingsTextField(
                    label = "Bucket",
                    value = settings.oss.bucket,
                    onChange = { store.edit(settings.copy(oss = settings.oss.copy(bucket = it.trim()))) },
                )
                SettingsTextField(
                    label = stringResource(R.string.speech_oss_prefix),
                    value = settings.oss.prefix,
                    onChange = { store.edit(settings.copy(oss = settings.oss.copy(prefix = it.trim()))) },
                )
                SettingsTextField(
                    label = "AccessKey ID",
                    value = store.credentials.ossAccessKeyId,
                    secret = true,
                    onChange = { store.credential(SpeechCredentialField.OSS_KEY_ID, it.trim()) },
                )
                SettingsTextField(
                    label = "AccessKey Secret",
                    value = store.credentials.ossAccessKeySecret,
                    secret = true,
                    onChange = { store.credential(SpeechCredentialField.OSS_KEY_SECRET, it.trim()) },
                )
            }
        }
        SpeechNote(stringResource(R.string.speech_oss_note))
    }
}

@Composable
private fun SpeechResultSection(store: SpeechSettingsStore) {
    val settings = store.settings
    val streaming = settings.asr == AsrProvider.QWEN_REALTIME || settings.asr == AsrProvider.DOUBAO
    val options = SpeechSettings.AUTO_SEND_SILENCE_OPTIONS
    val optionLabels = options.map { millis ->
        if (millis == 0) {
            stringResource(R.string.speech_auto_send_off)
        } else {
            stringResource(R.string.speech_auto_send_seconds, (millis / 1_000f).toString().removeSuffix(".0"))
        }
    }
    val selectedOptionIndex = options.indexOf(settings.autoSendSilenceMs)
        .takeIf { it >= 0 }
        ?: options.indexOf(SpeechSettings.DEFAULT_AUTO_SEND_SILENCE_MS)

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_group_result)) {
            if (streaming) {
                GlassDropdownPreference(
                    title = stringResource(R.string.speech_auto_send_title),
                    items = optionLabels,
                    selectedIndex = selectedOptionIndex,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        options.getOrNull(index)?.let { store.edit(settings.copy(autoSendSilenceMs = it)) }
                    },
                )
            }
            SwitchPreference(
                title = stringResource(R.string.speech_refine_title),
                summary = stringResource(R.string.speech_refine_summary),
                checked = settings.refineTranscript,
                onCheckedChange = { store.edit(settings.copy(refineTranscript = it)) },
            )
        }
        if (streaming) SpeechNote(stringResource(R.string.speech_auto_send_note))
    }
}

@Composable
private fun SpeechRecognitionTestSection(store: SpeechSettingsStore) {
    val state by store.recognition.state.collectAsStateWithLifecycle()
    val request = rememberSpeechPermission { store.recognition.start(store.settings, store.credentials) }
    val summary = state.error
        ?: state.preview.take(200).ifBlank { state.progress }.ifBlank { null }
    val title = stringResource(if (state.active) R.string.speech_test_finish else R.string.speech_test_recognition)

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_test_recognition)) {
            BasicComponent(
                title = title,
                summary = summary,
                summaryColor = BasicComponentDefaults.summaryColor(
                    color = if (state.error != null) StatusError else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                ),
                enabled = !store.saving,
                onClick = { if (state.active) store.recognition.finish() else request() },
                endActions = if (state.active) {
                    {
                        TextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { store.recognition.cancel() },
                            minWidth = 0.dp,
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else null,
            )
        }
        SpeechNote(stringResource(R.string.speech_test_note))
    }
}

@Composable
private fun SpeechPreviewSection(store: SpeechSettingsStore) {
    val playback by store.playback.state.collectAsStateWithLifecycle()
    val playing = playback.messageId != null
    val defaultText = stringResource(R.string.speech_preview_default_text)
    var text by rememberSaveable { mutableStateOf(defaultText) }
    val title = stringResource(if (playing) R.string.speech_preview_stop else R.string.speech_preview_voice)
    val summary = playback.error ?: if (playback.loading) stringResource(R.string.speech_preview_loading) else null

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_preview_voice)) {
            SpeechFieldColumn {
                SettingsTextField(
                    label = stringResource(R.string.speech_preview_text),
                    value = text,
                    singleLine = false,
                    enabled = !store.saving,
                    inputTransformation = InputTransformation.maxLengthReject(500),
                    onChange = {
                        store.playback.stop()
                        text = it
                    },
                )
            }
            BasicComponent(
                title = title,
                summary = summary,
                summaryColor = if (playback.error != null) {
                    BasicComponentDefaults.summaryColor(color = MiuixTheme.colorScheme.error)
                } else {
                    BasicComponentDefaults.summaryColor()
                },
                enabled = !store.saving && text.isNotBlank(),
                onClick = {
                    if (playing) {
                        store.playback.stop()
                    } else {
                        store.playback.speak("preview", text, store.settings, store.credentials)
                    }
                },
            )
        }
        SpeechNote(stringResource(R.string.speech_preview_note))
    }
}
