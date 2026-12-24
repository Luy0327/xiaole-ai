package io.github.luy.xiaoleai.ui.screens.imagegen

import io.github.luy.xiaoleai.data.model.ImageGenBackend
import io.github.luy.xiaoleai.data.model.ImageGenCredentials
import io.github.luy.xiaoleai.data.model.ImageGenSettings

/** Only connection changes invalidate a downloaded catalog; choosing a model does not. */
internal data class ImageGenCatalogConnection(
    private val backend: ImageGenBackend,
    private val config: Any,
    private val key: String,
) {
    override fun toString(): String = "ImageGenCatalogConnection(redacted)"

    companion object {
        fun of(settings: ImageGenSettings, credentials: ImageGenCredentials): ImageGenCatalogConnection = when (settings.backend) {
            ImageGenBackend.GEMINI -> ImageGenCatalogConnection(settings.backend, settings.gemini.copy(model = ""), credentials.geminiApiKey)
            ImageGenBackend.OPENAI_COMPATIBLE -> ImageGenCatalogConnection(settings.backend, settings.openAi.copy(model = "", quality = "auto"), credentials.openAiApiKey)
            ImageGenBackend.XAI -> ImageGenCatalogConnection(settings.backend, settings.xai.copy(model = ""), credentials.xaiApiKey)
            ImageGenBackend.DOUBAO -> ImageGenCatalogConnection(settings.backend, settings.doubao.copy(model = "", watermark = false), credentials.doubaoApiKey)
            ImageGenBackend.QWEN -> ImageGenCatalogConnection(settings.backend, settings.qwen.copy(model = "", promptExtend = true, watermark = false), credentials.qwenApiKey)
            ImageGenBackend.SILICONFLOW -> ImageGenCatalogConnection(settings.backend, settings.siliconFlow.copy(model = ""), credentials.siliconFlowApiKey)
        }
    }
}
