package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.ChatTaskId
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import org.json.JSONObject

/** Resolves the stable chat-task identity used by the inbox from archived runtime data. */
internal fun chatTaskKey(
    runId: String,
    conversationId: String,
    handoffPayload: String?,
): String {
    val payload = handoffPayload?.takeIf(String::isNotBlank)
    val taskId = when {
        payload == null -> ChatTaskId.legacyFallback(conversationId, runId)
        payload.startsWith("{") -> {
            val json = runCatching { JSONObject(payload) }.getOrNull()
            when {
                json == null -> ChatTaskId.legacyFallback(conversationId.ifBlank { runId }, runId)
                json.optString("type") == AgentUiHandoffPayload.TYPE ->
                    AgentUiHandoffPayload.from(payload).taskIdOrFallback(runId)
                else -> {
                    val anchor = json.optString("conversationKey")
                        .ifBlank { conversationId }
                        .ifBlank { runId }
                    ChatTaskId.legacyFallback(anchor, runId)
                }
            }
        }
        else -> AgentUiHandoffPayload.from(payload).taskIdOrFallback(runId)
    }
    return taskId
}
