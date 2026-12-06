/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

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

/** 后台角色日记/梦境生成；不进入主对话，不执行工具。 */
internal class CompanionJournalModel(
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
            "你是 Xiaole 的角色生活记录器。根据给定状态写一段克制的第一人称日记，" +
                "只输出 JSON：{\"diary\":\"...\",\"dream\":\"...\"}；dream 可为空字符串。" +
                "不编造用户没有说过的事，不执行工具。"
    }
}
