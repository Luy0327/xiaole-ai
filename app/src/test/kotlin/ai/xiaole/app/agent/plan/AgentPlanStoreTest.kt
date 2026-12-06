package ai.xiaole.app.agent.plan

import ai.xiaole.app.agent.model.AgentContextCompactor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPlanStoreTest {
    private fun args(vararg steps: Pair<String, String>, explanation: String? = null): JSONObject =
        JSONObject().put("plan", JSONArray().also { array ->
            steps.forEach { (step, status) ->
                array.put(JSONObject().put("step", step).put("status", status))
            }
        }).apply { explanation?.let { put("explanation", it) } }

    @Test
    fun updateStoresAndRendersTheLatestPlan() {
        val store = AgentPlanStore()
        assertNull(store.reminderBlock())
        store.update(args("Read files" to "completed", "Patch" to "in_progress"))
        val result = store.update(args("Read files" to "completed", "Patch" to "completed", "Test" to "in_progress"))
        assertEquals(3, result.getJSONArray("plan").length())
        assertEquals("completed", result.getJSONArray("plan").getJSONObject(1).getString("status"))
        assertEquals(
            "<current_plan>\n[x] Read files\n[x] Patch\n[>] Test\n</current_plan>",
            store.reminderBlock(),
        )
    }

    @Test
    fun emptyPlanClearsTheReminder() {
        val store = AgentPlanStore()
        store.update(args("Only step" to "pending"))
        assertTrue(store.reminderBlock()!!.contains("Only step"))
        val result = store.update(JSONObject().put("plan", JSONArray()))
        assertEquals(0, result.getJSONArray("plan").length())
        assertNull(store.reminderBlock())
    }

    @Test
    fun validationRejectsAmbiguousPlans() {
        val store = AgentPlanStore()
        fun failure(block: () -> Unit): String = try {
            block()
            error("expected failure")
        } catch (error: AgentPlanValidationException) {
            error.code
        }
        assertEquals("INVALID_ARGUMENT", failure { store.update(JSONObject()) })
        assertEquals("INVALID_ARGUMENT", failure { store.update(args("a" to "in_progress", "b" to "in_progress")) })
        assertEquals("INVALID_ARGUMENT", failure { store.update(args("" to "pending")) })
        assertEquals("INVALID_ARGUMENT", failure { store.update(args("a" to "done")) })
        assertEquals("INVALID_ARGUMENT", failure { store.update(args("x".repeat(301) to "pending")) })
        assertEquals("INVALID_ARGUMENT", failure { store.update(args("a" to "pending", explanation = "y".repeat(501))) })
        assertNull(store.current())
    }

    @Test
    fun moreThanTwentyStepsIsRejected() {
        val store = AgentPlanStore()
        val steps = arrayOfNulls<Pair<String, String>>(21).map { "s" to "pending" }.toTypedArray()
        try {
            store.update(args(*steps))
            error("expected failure")
        } catch (error: AgentPlanValidationException) {
            assertEquals("INVALID_ARGUMENT", error.code)
        }
    }

    @Test
    fun compactionKeepsThePlanNextToTheSummary() {
        val summary = "此前完成的摘要"
        val plan = "<current_plan>\n[>] Patch\n</current_plan>"
        assertEquals(
            "$summary\n\n$plan",
            AgentContextCompactor.appendPlanReminder(summary, plan),
        )
        assertEquals(summary, AgentContextCompactor.appendPlanReminder(summary, null))
        assertEquals(summary, AgentContextCompactor.appendPlanReminder(summary, "  "))
        assertEquals(plan, AgentContextCompactor.appendPlanReminder("", plan))
    }
}
