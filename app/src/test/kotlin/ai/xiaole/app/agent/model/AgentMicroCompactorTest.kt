package ai.xiaole.app.agent.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMicroCompactorTest {
    private fun message(role: String, content: String, extra: JSONObject.() -> Unit = {}): JSONObject =
        JSONObject().put("role", role).put("content", content).apply(extra)

    private fun conversation(turns: Int, resultLength: Int = 1_000): JSONArray {
        val messages = JSONArray()
        messages.put(message("system", "system prompt"))
        for (turn in 1..turns) {
            messages.put(message("user", "question $turn"))
            messages.put(message("assistant", "").put("tool_calls", JSONArray()))
            messages.put(
                message("tool", "x".repeat(resultLength))
                    .put("tool_call_id", "call-$turn")
                    .put("tool", "read_file"),
            )
            messages.put(message("assistant", "answer $turn"))
        }
        return messages
    }

    @Test
    fun onlyToolResultsOlderThanTheKeptTurnsAreFolded() {
        val messages = conversation(turns = 6)
        val folded = AgentMicroCompactor.prune(messages, systemCount = 1, keepUserTurns = 4)
        assertEquals(2, folded)
        // 第 1、2 轮的 tool 结果被折叠。
        assertEquals(AgentMicroCompactor.FOLDED_TEXT, messages.getJSONObject(3).getString("content"))
        assertEquals(AgentMicroCompactor.FOLDED_TEXT, messages.getJSONObject(7).getString("content"))
        // 最近 4 轮保持原样，普通消息不受影响。
        assertTrue(messages.getJSONObject(11).getString("content").startsWith("xxx"))
        assertEquals("question 3", messages.getJSONObject(9).getString("content"))
        assertEquals("answer 6", messages.getJSONObject(24).getString("content"))
    }

    @Test
    fun secondPassIsIdempotent() {
        val messages = conversation(turns = 6)
        assertEquals(2, AgentMicroCompactor.prune(messages, systemCount = 1))
        assertEquals(0, AgentMicroCompactor.prune(messages, systemCount = 1))
    }

    @Test
    fun shortResultsAndThePlanStayReadable() {
        val messages = JSONArray()
        messages.put(message("system", "system prompt"))
        for (turn in 1..5) {
            messages.put(message("user", "q$turn"))
            messages.put(
                message("tool", if (turn == 1) "{\"ok\":true,\"tool\":\"update_plan\"}" else "tiny")
                    .put("tool_call_id", "c$turn"),
            )
        }
        assertEquals(0, AgentMicroCompactor.prune(messages, systemCount = 1, keepUserTurns = 2))
        assertEquals("{\"ok\":true,\"tool\":\"update_plan\"}", messages.getJSONObject(2).getString("content"))
    }

    @Test
    fun nothingIsFoldedWithoutEnoughTurns() {
        val messages = conversation(turns = 4)
        assertEquals(0, AgentMicroCompactor.prune(messages, systemCount = 1, keepUserTurns = 4))
        assertFalse(messages.getJSONObject(3).getString("content").contains("折叠"))
    }

    @Test
    fun pressureNoticesDoNotConsumeKeptTurns() {
        val messages = JSONArray()
        messages.put(message("system", "system prompt"))
        for (turn in 1..5) {
            messages.put(message("user", "q$turn"))
            messages.put(message("tool", "x".repeat(1_000)).put("tool_call_id", "c$turn"))
            messages.put(
                message("user", "[上下文提示] 已使用约 65%").put("_xiaole_context_notice", true),
            )
        }
        val folded = AgentMicroCompactor.prune(messages, systemCount = 1, keepUserTurns = 4)
        assertEquals(1, folded)
    }

    @Test
    fun userAndAssistantTextIsNeverRewritten() {
        val messages = conversation(turns = 6)
        AgentMicroCompactor.prune(messages, systemCount = 1, keepUserTurns = 2)
        assertEquals("question 1", messages.getJSONObject(1).getString("content"))
        assertEquals("answer 1", messages.getJSONObject(4).getString("content"))
        assertTrue(messages.getJSONObject(3).has("_xiaole_folded"))
    }
}
