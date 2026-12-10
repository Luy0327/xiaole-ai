package ai.xiaole.app.ui.screens.tools

import kotlinx.coroutines.Job
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.web.ConfigurableWebBackends
import ai.xiaole.app.agent.web.WebHttpTransport
import ai.xiaole.app.core.AppStrings
import ai.xiaole.app.data.model.WebToolBackend
import ai.xiaole.app.data.model.WebToolsCredentials
import ai.xiaole.app.data.model.WebToolsSettings
import ai.xiaole.app.data.repository.WebToolsCredentialsUnavailable
import ai.xiaole.app.data.repository.WebToolsSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class WebToolsValidationFailure(val userMessage: String) : IllegalArgumentException(userMessage)

internal class WebToolsSettingsStore(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var settings by mutableStateOf(WebToolsSettings())
        private set
    var credentials by mutableStateOf(WebToolsCredentials())
        private set
    var hasProviderDeepSeekKey by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var messageIsError by mutableStateOf(false)
        private set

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
                settings = WebToolsSettingsRepository.settings()
                hasProviderDeepSeekKey = WebToolsSettingsRepository.deepSeekProviderCredentials() != null
                try {
                    credentials = WebToolsSettingsRepository.credentials(context)
                } catch (_: WebToolsCredentialsUnavailable) {
                    message = context.getString(R.string.web_tools_credentials_lost)
                    messageIsError = true
                }
                loaded = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                message = context.getString(R.string.web_tools_load_failed)
                messageIsError = true
            }
        }
    }

    fun edit(value: WebToolsSettings) {
        settings = value
        message = null
    }

    fun editCredentials(value: WebToolsCredentials) {
        credentials = value
        message = null
    }

    fun save() {
        if (!loaded || saving) return
        val config = settings
        val secrets = credentials
        saving = true
        scope.launch {
            try {
                val latestProviderDeepSeek = WebToolsSettingsRepository.deepSeekProviderCredentials() != null
                hasProviderDeepSeekKey = latestProviderDeepSeek
                validateWebToolsSettings(config, secrets, latestProviderDeepSeek)
                WebToolsSettingsRepository.saveCredentials(context, secrets)
                WebToolsSettingsRepository.save(config)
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
                val reason = (error as? WebToolsValidationFailure)?.userMessage
                    ?: context.getString(R.string.speech_save_retry)
                message = context.getString(R.string.speech_save_failed, reason)
                messageIsError = true
            } finally {
                saving = false
            }
        }
    }
}

internal fun validateWebToolsSettings(
    settings: WebToolsSettings,
    credentials: WebToolsCredentials,
    hasProviderDeepSeekKey: Boolean,
) {
    val usesDeepSeek = settings.searchBackend == WebToolBackend.DEEPSEEK ||
        settings.fetchBackend == WebToolBackend.DEEPSEEK
    if (usesDeepSeek) {
        if (credentials.deepSeekApiKey.isBlank() && !hasProviderDeepSeekKey) {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_deepseek_key_required,
                    "请填写 DeepSeek API Key，或先在模型提供商中配置 DeepSeek",
                ),
            )
        }
        runCatching {
            ConfigurableWebBackends.deepSeekEndpoint(settings.deepSeek.baseUrl, "search")
        }.getOrElse {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_deepseek_url_invalid,
                    "DeepSeek Base URL 须为合法的 HTTP(S) 地址",
                ),
            )
        }
    }
    if (settings.searchBackend == WebToolBackend.CUSTOM) {
        val rawUrl = settings.customSearch.url.trim()
        if (rawUrl.isEmpty()) {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_custom_search_url_required,
                    "请填写自定义搜索接口地址",
                ),
            )
        }
        val probeUrl = rawUrl
            .replace("{{query}}", "xiaole")
            .replace("{{raw_query}}", "xiaole")
            .replace("{{count}}", "5")
        runCatching { WebHttpTransport.validateUrl(probeUrl) }.getOrElse {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_custom_search_url_invalid,
                    "自定义搜索接口须为合法的 HTTP(S) 地址",
                ),
            )
        }
        runCatching {
            ConfigurableWebBackends.parseCustomHeaders(
                settings.customSearch.headersText,
                credentials.customSearchApiKey,
            )
        }.getOrElse {
            throw WebToolsValidationFailure(
                it.message ?: AppStrings.get(
                    R.string.ui_misc_web_custom_search_headers_invalid,
                    "自定义搜索请求头格式无效",
                ),
            )
        }
    }
    if (settings.fetchBackend == WebToolBackend.CUSTOM) {
        val rawUrl = settings.customFetch.url.trim()
        if (rawUrl.isEmpty()) {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_custom_fetch_url_required,
                    "请填写自定义读取接口地址",
                ),
            )
        }
        val probeUrl = rawUrl
            .replace("{{url}}", "https%3A%2F%2Fexample.com")
            .replace("{{raw_url}}", "https://example.com")
        runCatching { WebHttpTransport.validateUrl(probeUrl) }.getOrElse {
            throw WebToolsValidationFailure(
                AppStrings.get(
                    R.string.ui_misc_web_custom_fetch_url_invalid,
                    "自定义读取接口须为合法的 HTTP(S) 地址",
                ),
            )
        }
        runCatching {
            ConfigurableWebBackends.parseCustomHeaders(
                settings.customFetch.headersText,
                credentials.customFetchApiKey,
            )
        }.getOrElse {
            throw WebToolsValidationFailure(
                it.message ?: AppStrings.get(
                    R.string.ui_misc_web_custom_fetch_headers_invalid,
                    "自定义读取请求头格式无效",
                ),
            )
        }
    }
}
