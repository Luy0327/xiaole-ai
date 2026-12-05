package ai.xiaole.app.agent.runtime.ipc

import ai.xiaole.app.agent.runtime.ChatTaskId
import org.json.JSONArray
import org.json.JSONObject

internal data class AgentUiHandoffPayload(
    val conversationId: String,
    /** Chat Task 稳定 ID（design_draft §5.1.1）；旧 payload 缺省为空 → 调用方按 legacyFallback 归组。 */
    val taskId: String = "",
    val promptSupplement: Supplement? = null,
    val supplements: List<Supplement> = emptyList(),
) {
    val lastSupplementIndex: Int
        get() = (listOfNotNull(promptSupplement?.index) + supplements.map { it.index }).maxOrNull() ?: 0

    fun promptMessageId(runId: String): String =
        promptSupplement?.let { "user-$runId-supplement-${it.index}" } ?: "user-$runId"

    /** 归组键：有 Task ID 用之；旧记录退化为 (conversationId, runId) 单 Run Task。 */
    fun taskIdOrFallback(runId: String): String =
        taskId.ifBlank { ChatTaskId.legacyFallback(conversationId, runId) }

    data class Supplement(
        val index: Int,
        val text: String,
        val createdAt: Long,
    )

    fun toJson(): String =
        JSONObject()
            .put("type", TYPE)
            .put("version", VERSION)
            .put("conversationId", conversationId)
            .put("taskId", taskId)
            .also { json ->
                promptSupplement?.let { json.put("promptSupplement", it.toJson()) }
            }
            .put(
                "supplements",
                JSONArray().also { array ->
                    supplements.forEach { supplement ->
                        array.put(
                            supplement.toJson()
                        )
                    }
                }
            )
            .toString()

    companion object {
        internal const val TYPE = "agent_ui_handoff"
        private const val VERSION = 3

        /**
         * Chat run 的 handoff payload：派发时已知持久化用户消息 ID → 显式 Task ID；
         * 无消息 ID（角色改写等旧路径）留空，读取方按 (conversationId, runId) 退化为单 Run Task。
         */
        fun forChatRun(conversationId: String, originUserMessageId: String?): AgentUiHandoffPayload =
            AgentUiHandoffPayload(
                conversationId = conversationId,
                taskId = originUserMessageId?.let { ChatTaskId.of(conversationId, it) } ?: "",
            )

        fun from(raw: String): AgentUiHandoffPayload {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) {
                return AgentUiHandoffPayload(conversationId = trimmed)
            }
            return runCatching {
                val json = JSONObject(trimmed)
                if (json.optString("type") != TYPE) {
                    return@runCatching AgentUiHandoffPayload(conversationId = trimmed)
                }
                val supplementsJson = json.optJSONArray("supplements") ?: JSONArray()
                AgentUiHandoffPayload(
                    conversationId = json.optString("conversationId"),
                    taskId = json.optString("taskId"),
                    promptSupplement = json.optJSONObject("promptSupplement")
                        ?.toSupplement(defaultIndex = 1),
                    supplements = (0 until supplementsJson.length()).mapNotNull { index ->
                        supplementsJson.optJSONObject(index)?.toSupplement(index + 1)
                    }
                )
            }.getOrDefault(AgentUiHandoffPayload(conversationId = trimmed))
        }

        private fun JSONObject.toSupplement(defaultIndex: Int): Supplement? {
            val text = optString("text").trim()
            if (text.isBlank()) return null
            return Supplement(
                index = optInt("index", defaultIndex),
                text = text,
                createdAt = optLong("createdAt"),
            )
        }
    }

    private fun Supplement.toJson(): JSONObject =
        JSONObject()
            .put("index", index)
            .put("text", text)
            .put("createdAt", createdAt)
}
