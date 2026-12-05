package ai.xiaole.app.agent.runtime

import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.data.model.OpenAiEndpointMode
import ai.xiaole.app.data.model.ProviderAuthModes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * design_draft §5.1.1 R28：补充输入是新的持久化用户消息 → 新 Task；
 * 同一次任务的重跑/编辑才沿用 Task ID。AgentContinuationBuilder 构造后续回合时不得继承旧 Task ID。
 */
class AgentContinuationBuilderTaskIdTest {

    private fun config() = AgentModelClient.ModelConfig(
        providerId = "test-provider",
        baseUrl = "https://example.invalid/v1",
        apiKey = "unused",
        model = "test-model",
        systemPrompt = "",
        authMode = ProviderAuthModes.API_KEY,
        openAiEndpointMode = OpenAiEndpointMode.CHAT_COMPLETIONS,
    )

    private fun request(taskId: String) = AgentRuntimeWire.RunRequest(
        runId = "run-old",
        prompt = "original prompt",
        config = config(),
        images = emptyList(),
        handoff = AgentRuntimeWire.EntryHandoff(
            id = "run-old",
            source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
            payload = AgentUiHandoffPayload(conversationId = "conv-1", taskId = taskId).toJson(),
            dismissEntrySurfaceOnForegroundOperation = false,
        ),
    )

    private fun response() = AgentModelClient.ModelResponse.Text(content = "done")

    @Test
    fun continuation_createsNewTaskId_fromItsSupplementMessageId() {
        val originalTaskId = ChatTaskId.of("conv-1", "user-run-old")
        val next = AgentContinuationBuilder.build(
            request = request(taskId = originalTaskId),
            response = response(),
            supplement = "and then?",
            newRunId = "run-new",
        )
        val payload = AgentUiHandoffPayload.from(next.handoff!!.payload)
        val expected = ChatTaskId.of("conv-1", payload.promptMessageId("run-new"))
        assertEquals(expected, payload.taskId)
        assertNotEquals(originalTaskId, payload.taskId)
    }

    @Test
    fun continuation_ofLegacyPayload_stillGetsExplicitNewTaskId() {
        val next = AgentContinuationBuilder.build(
            request = request(taskId = ""),
            response = response(),
            supplement = "follow up",
            newRunId = "run-new2",
        )
        val payload = AgentUiHandoffPayload.from(next.handoff!!.payload)
        assertEquals(ChatTaskId.of("conv-1", payload.promptMessageId("run-new2")), payload.taskId)
    }

    @Test
    fun continuation_keepsConversationIdentity() {
        val next = AgentContinuationBuilder.build(
            request = request(taskId = ChatTaskId.of("conv-1", "user-run-old")),
            response = response(),
            supplement = "next turn",
            newRunId = "run-new3",
        )
        val payload = AgentUiHandoffPayload.from(next.handoff!!.payload)
        assertEquals("conv-1", payload.conversationId)
        assertEquals("run-new3", next.runId)
    }
}
