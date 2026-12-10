package ai.xiaole.app.ui.screens.voice

import kotlinx.coroutines.Job
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import ai.xiaole.app.R
import ai.xiaole.app.agent.voice.audio.SpeechFailure
import ai.xiaole.app.agent.voice.asr.SpeechInputController
import ai.xiaole.app.agent.voice.tts.SpeechPlaybackController
import ai.xiaole.app.data.model.SpeechCredentialField
import ai.xiaole.app.data.model.SpeechCredentials
import ai.xiaole.app.data.model.SpeechSettings
import ai.xiaole.app.data.repository.SpeechCredentialsUnavailable
import ai.xiaole.app.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 单个子页面的语音配置草稿：进入页面时加载，编辑只改内存，点击保存先执行页面自己的
 * 校验再整体落盘。跨页面不共享草稿，未保存的修改离开页面即丢弃。
 */
internal class SpeechSettingsStore(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var settings by mutableStateOf(SpeechSettings())
        private set
    var credentials by mutableStateOf(SpeechCredentials())
        private set
    var loaded by mutableStateOf(false)
        private set
    var hasProviderDeepSeekKey by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var messageIsError by mutableStateOf(false)
        private set
    val recognition = SpeechInputController(context, scope, onResult = {
        message = context.getString(R.string.speech_test_result, it)
        messageIsError = false
    })
    val playback = SpeechPlaybackController(context, scope)

    private var loadJob: Job? = null

    init {
        reload()
    }

    /** 加载失败后可重试；已加载或正在加载时忽略。 */
    fun reload() {
        if (loaded || loadJob?.isActive == true) return
        message = null
        messageIsError = false
        loadJob = scope.launch {
            try {
                settings = SpeechSettingsRepository.settings()
                hasProviderDeepSeekKey = SpeechSettingsRepository.deepSeekProviderCredentials() != null
                try {
                    credentials = SpeechSettingsRepository.credentials(context)
                } catch (_: SpeechCredentialsUnavailable) {
                    message = context.getString(R.string.speech_credentials_lost)
                    messageIsError = true
                }
                loaded = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                message = context.getString(R.string.speech_load_failed)
                messageIsError = true
            }
        }
    }

    fun edit(value: SpeechSettings) {
        stop()
        settings = value
        message = null
    }

    fun credential(field: SpeechCredentialField, value: String) {
        stop()
        credentials = credentials.withValue(field, value)
        message = null
    }

    fun stop() {
        recognition.cancel()
        playback.stop()
    }

    /** [validate] 由页面按自己的方向提供（识别 / 播报 / 不校验），校验失败即中断保存。 */
    fun save(validate: () -> Unit) {
        if (!loaded || saving) return
        val config = settings
        val secrets = credentials
        stop()
        try {
            validate()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = (error as? SpeechFailure)?.userMessage
                ?: context.getString(R.string.speech_save_retry)
            message = context.getString(R.string.speech_save_failed, reason)
            messageIsError = true
            return
        }
        saving = true
        scope.launch {
            try {
                SpeechSettingsRepository.saveCredentials(context, secrets)
                SpeechSettingsRepository.save(config)
                message = context.getString(
                    if (settings === config && credentials === secrets) {
                        R.string.speech_saved
                    } else {
                        R.string.speech_saved_with_pending
                    },
                )
                messageIsError = false
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val reason = (error as? SpeechFailure)?.userMessage
                    ?: context.getString(R.string.speech_save_retry)
                message = context.getString(R.string.speech_save_failed, reason)
                messageIsError = true
            } finally {
                saving = false
            }
        }
    }
}
