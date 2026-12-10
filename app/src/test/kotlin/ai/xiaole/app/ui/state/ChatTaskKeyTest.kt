package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.ChatTaskId
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChatTaskKeyTest {
    @Test
    fun prefersTaskIdFromHandoffPayload() {
        val taskId = ChatTaskId.of("conv-1", "user-9")
        val payload = AgentUiHandoffPayload(conversationId = "conv-1", taskId = taskId).toJson()

        assertEquals(taskId, chatTaskKey("run-1", "conv-1", payload))
    }

    @Test
    fun legacyPayloadWithoutTaskIdFallsBackToConversationAndRun() {
        val payload = """{"type":"agent_ui_handoff","version":2,"conversationId":"conv-1","supplements":[]}"""

        assertEquals(ChatTaskId.legacyFallback("conv-1", "run-old"), chatTaskKey("run-old", "conv-1", payload))
    }

    @Test
    fun externalPayloadUsesConversationKeyWithoutLeakingContent() {
        val secret = "private user text"
        val payload = """{"type":"agent_external_archive","conversationKey":"ck-1","userText":"$secret"}"""

        val taskId = chatTaskKey("run-9", "", payload)

        assertEquals(ChatTaskId.legacyFallback("ck-1", "run-9"), taskId)
        assertFalse(taskId.contains(secret))
    }

    @Test
    fun missingPayloadUsesLegacyConversationAndRunIdentity() {
        assertEquals(ChatTaskId.legacyFallback("conv-7", "run-3"), chatTaskKey("run-3", "conv-7", null))
    }
}
