package ai.xiaole.app.agent.harness

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolResultProjectionTest {

    private fun legacy(tool: String, block: JSONObject.() -> Unit): String =
        JSONObject().put("ok", true).put("tool", tool).apply(block).toString()

    @Test
    fun existingToolsKeepTheirJsonContract() {
        val raw = legacy("read_file") {
            put("path", "src/Main.kt").put("revision", "r1").put("content", "fun main() = Unit")
        }
        assertEquals(raw, ToolResultProjector.project("read_file", raw))
        assertEquals("plain stdout", ToolResultProjector.project("terminal", "plain stdout"))
    }

    @Test
    fun applyPatchSummarisesEachFileInsteadOfDumpingJson() {
        val files = JSONArray()
            .put(JSONObject().put("path", "a.txt").put("action", "add").put("added_lines", 2))
            .put(JSONObject().put("path", "b.txt").put("action", "update").put("added_lines", 1).put("removed_lines", 1))
        val raw = legacy("apply_patch") { put("operations", 2).put("files", files) }
        assertEquals(
            "Applied 2 file operation(s).\nadd a.txt (+2 -0)\nupdate b.txt (+1 -1)",
            ToolResultProjector.project("apply_patch", raw),
        )
    }

    @Test
    fun planUpdateRendersAChecklist() {
        val plan = JSONArray()
            .put(JSONObject().put("step", "Read the file").put("status", "completed"))
            .put(JSONObject().put("step", "Apply the patch").put("status", "in_progress"))
            .put(JSONObject().put("step", "Run tests").put("status", "pending"))
        val raw = legacy("update_plan") { put("plan", plan).put("explanation", "starting the edit") }
        assertEquals(
            "Plan updated:\n[x] Read the file\n[>] Apply the patch\n[ ] Run tests\nstarting the edit",
            ToolResultProjector.project("update_plan", raw),
        )
    }

    @Test
    fun applyPatchErrorCarriesTheRecoveryInstruction() {
        val raw = JSONObject().put("ok", false).put("tool", "apply_patch")
            .put("code", "MATCH_NOT_FOUND").put("message", "补丁上下文未匹配").toString()
        val formatted = ToolResultProjector.project("apply_patch", raw)
        assertTrue(formatted, formatted.startsWith("Error: 补丁上下文未匹配 [MATCH_NOT_FOUND]"))
        assertTrue(formatted, formatted.contains("Read the file again"))
    }

    @Test
    fun unknownFailureStillTellsTheModelNotToLoop() {
        val raw = JSONObject().put("ok", false).put("code", "TOOL_DISABLED")
            .put("message", "工具已关闭").toString()
        val formatted = ToolResultProjector.project("apply_patch", raw)
        assertTrue(formatted, formatted.contains("Do not retry"))
    }

    @Test
    fun plainTextPassesThroughTextToolsUnchanged() {
        val raw = "not a json envelope"
        assertEquals(raw, ToolResultProjector.project("update_plan", raw))
    }

    @Test
    fun clearedPlanIsReportedExplicitly() {
        val raw = legacy("update_plan") { put("plan", JSONArray()) }
        assertEquals("Plan cleared.", ToolResultProjector.project("update_plan", raw))
    }
}
