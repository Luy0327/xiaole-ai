package ai.xiaole.app.agent.model.provider

import ai.xiaole.app.data.model.GeminiEndpointMode
import ai.xiaole.app.data.model.ProviderTypes
import ai.xiaole.app.data.model.OpenAiEndpointMode
import ai.xiaole.app.data.provider.ProviderConnectionProfile
import ai.xiaole.app.agent.model.provider.gemini.GeminiInteractionsProvider
import ai.xiaole.app.agent.model.provider.gemini.VertexGenerateContentProvider
import ai.xiaole.app.agent.model.provider.openai.OpenAiChatCompletionsProvider
import ai.xiaole.app.agent.model.provider.openai.OpenAiResponsesProvider

internal object ProviderClientFactory {

    fun getClient(config: AgentModelClient.ModelConfig): AgentProviderClient {
        ProviderConnectionProfile.forAuthMode(config.authMode)?.let { profile ->
            return when (profile.endpointMode) {
                OpenAiEndpointMode.RESPONSES -> OpenAiResponsesProvider
                else -> OpenAiChatCompletionsProvider
            }
        }
        return when (config.providerType) {
            ProviderTypes.OPENAI_COMPATIBLE -> when (config.openAiEndpointMode) {
                OpenAiEndpointMode.RESPONSES -> OpenAiResponsesProvider
                else -> OpenAiChatCompletionsProvider
            }
            ProviderTypes.ANTHROPIC -> AnthropicMessagesProvider
            ProviderTypes.GEMINI -> when (GeminiEndpointMode.normalize(config.geminiEndpointMode)) {
                GeminiEndpointMode.VERTEX_AI -> VertexGenerateContentProvider
                else -> GeminiInteractionsProvider
            }
            else -> error("不支持的 Provider 协议类型：${config.providerType}")
        }
    }
}
