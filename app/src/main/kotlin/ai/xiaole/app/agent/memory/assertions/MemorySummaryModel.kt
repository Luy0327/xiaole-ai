/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import ai.xiaole.app.agent.model.AgentConversationCodec
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.model.provider.AgentProviderClient
import ai.xiaole.app.agent.model.provider.AssistantStopReason
import ai.xiaole.app.agent.model.provider.ProviderClientFactory
import ai.xiaole.app.agent.model.provider.ProviderRequest
import ai.xiaole.app.agent.model.provider.ProviderRequestPurpose
import ai.xiaole.app.agent.runtime.AgentRunController
import ai.xiaole.app.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/** 后台记忆总结调用；与标题生成一样不进入主对话，不执行工具。 */
internal class MemorySummaryModel(
    private val loadConfig: suspend (String?) -> AgentModelClient.ModelConfig? =
        { RuntimeConfigRepository.currentRuntimeConfig() },
    private val providerFor: (AgentModelClient.ModelConfig) -> AgentProviderClient =
        ProviderClientFactory::getClient,
    private val timeoutMs: Long = TIMEOUT_MS,
) {
    suspend fun complete(prompt: String): String? {
        val config = loadConfig(null) ?: return null
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            .put(AgentConversationCodec.userTextMessage(prompt))
        return withTimeout(timeoutMs) {
            coroutineScope {
                val controller = AgentRunController()
                val work = async(Dispatchers.IO) {
                    val response = providerFor(config).complete(
                        ProviderRequest(
                            config = config,
                            messages = messages,
                            tools = JSONArray(),
                            purpose = ProviderRequestPurpose.TITLE_GENERATION,
                        ),
                        controller,
                    )
                    if (response.stopReason != AssistantStopReason.END_TURN) {
                        return@async null
                    }
                    response.assistantMessage.optString("content").takeIf(String::isNotBlank)
                }
                try {
                    work.await()
                } catch (cancelled: CancellationException) {
                    controller.cancel()
                    throw cancelled
                }
            }
        }
    }

    companion object {
        private const val TIMEOUT_MS = 45_000L
        private const val SYSTEM_PROMPT =
            "你是 Xiaole 的长期记忆整理器。只按用户给出的 JSON 格式输出，不执行工具，不编造证据。"
    }
}
