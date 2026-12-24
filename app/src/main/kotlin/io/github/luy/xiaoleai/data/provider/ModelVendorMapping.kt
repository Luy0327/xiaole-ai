package io.github.luy.xiaoleai.data.provider

import io.github.luy.xiaoleai.data.model.ProviderSourceTypes

/** 按模型 ID 前缀认出所属厂商；用于思考档位与内置目录匹配，不依赖任何账户目录。 */
internal object ModelVendorMapping {
    fun vendorOf(modelId: String): String? {
        val id = modelId.trim().lowercase().substringAfterLast('/')
        return when {
            id.startsWith("gpt-") || id.startsWith("chatgpt-") || id.startsWith("codex-") ||
                Regex("^o[1-9](-|$)").containsMatchIn(id) -> ProviderSourceTypes.OPENAI
            id.startsWith("claude-") -> ProviderSourceTypes.ANTHROPIC
            id.startsWith("gemini-") -> ProviderSourceTypes.GEMINI
            id.startsWith("deepseek-") -> ProviderSourceTypes.DEEPSEEK
            id.startsWith("kimi-") || id.startsWith("moonshot-") -> ProviderSourceTypes.MOONSHOT
            id.startsWith("qwen") -> ProviderSourceTypes.BAILIAN
            id.startsWith("grok-") -> ProviderSourceTypes.XAI
            id.startsWith("minimax-") -> ProviderSourceTypes.MINIMAX
            id.startsWith("step-") -> ProviderSourceTypes.STEPFUN
            id.startsWith("mimo-") -> ProviderSourceTypes.MIMO
            else -> null
        }
    }
}
