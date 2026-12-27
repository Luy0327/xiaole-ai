package io.github.luy.xiaoleai.agent.goal

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AgentTaskCodecTest {
    @Test
    fun goalAndPlanRoundTrip() {
        val state = ConversationTaskState(
            goal = AgentGoal(
                id = "goal-1",
                objective = "让 CI 全绿",
                status = AgentGoalStatus.BLOCKED,
                createdAtMs = 10L,
                updatedAtMs = 20L,
                revision = 3,
                continuationTurns = 7,
                turnsSinceActivation = 4,
                statusNote = "需要签名密钥",
            ),
            plan = AgentTaskPlan(
                steps = listOf(
                    AgentPlanStep("定位失败用例", AgentPlanStepStatus.COMPLETED),
                    AgentPlanStep("修复", AgentPlanStepStatus.IN_PROGRESS),
                    AgentPlanStep("回归", AgentPlanStepStatus.PENDING),
                ),
                explanation = "按失败顺序处理",
                updatedAtMs = 30L,
            ),
        )

        assertEquals(state, AgentTaskCodec.decode(AgentTaskCodec.encode(state)))
    }

    @Test
    fun oldBudgetsAreNotReadOrWrittenBack() {
        val decoded = AgentTaskCodec.decode(
            """{"version":2,"max_continuations":1,"budget_override":{"modelRounds":1,"maxConcurrentSubagents":0},
                "goal":{"id":"g","objective":"继续已有任务","status":"active"},"execution_device_id":"phone"}""",
        )
        assertEquals("继续已有任务", decoded.goal?.objective)
        assertEquals("phone", decoded.executionDeviceId)
        val encoded = JSONObject(AgentTaskCodec.encode(decoded))
        assertFalse(encoded.has("budget_override"))
        assertFalse(encoded.has("max_continuations"))
    }

    @Test
    fun decodingSkipsUnknownStatusesAndEmptyInput() {
        assertEquals(ConversationTaskState.EMPTY, AgentTaskCodec.decode(null))
        assertEquals(ConversationTaskState.EMPTY, AgentTaskCodec.decode(""))

        val decoded = AgentTaskCodec.decode(
            """
            {"version":1,
             "goal":{"id":"g","objective":"x","status":"archived"},
             "plan":{"steps":[{"step":"a","status":"done"},{"step":"b","status":"pending"},{"step":"","status":"pending"}]}}
            """.trimIndent(),
        )

        assertNull(decoded.goal)
        assertEquals(listOf(AgentPlanStep("b", AgentPlanStepStatus.PENDING)), decoded.plan?.steps)
    }

    @Test
    fun olderGoalWithoutCountersGetsDefaults() {
        val decoded = AgentTaskCodec.decode("""{"goal":{"id":"g","objective":"x","status":"active"}}""")

        val goal = decoded.goal!!
        assertEquals(1, goal.revision)
        assertEquals(0, goal.continuationTurns)
        assertEquals(0, goal.turnsSinceActivation)
        assertEquals("", goal.statusNote)
    }
}
