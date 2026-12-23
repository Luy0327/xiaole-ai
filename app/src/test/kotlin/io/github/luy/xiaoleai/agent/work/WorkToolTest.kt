package io.github.luy.xiaoleai.agent.work

import io.github.luy.xiaoleai.agent.runtime.AgentRuntimeRunExecutor
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkToolTest {
    @Test
    fun workToolIsOnlyIncludedWhenRequestedAndSwitchedOn() {
        fun catalog(include: Boolean, enabled: Boolean = true) = AgentRuntimeRunExecutor.buildRunTools(
            mcpTools = JSONArray(),
            subagentAllowed = false,
            includeHistoryTool = false,
            includeCharacterMemoryTools = false,
            includeWorkTool = include,
            isToolEnabled = { enabled },
        )
        assertEquals(0, catalog(false).length())
        assertEquals(0, catalog(true, enabled = false).length())
        val function = catalog(true).getJSONObject(0).getJSONObject("function")
        assertEquals(WorkToolCatalog.TOOL_NAME, function.getString("name"))
        assertEquals(
            "[\"title\",\"files\"]",
            function.getJSONObject("parameters").getJSONArray("required").toString(),
        )
    }

    @Test
    fun schemaTellsTheModelThatIndexHtmlIsTheEntryAndVersionsAreFullSnapshots() {
        val function = WorkToolCatalog.schema().getJSONObject("function")
        val description = function.getString("description")
        val files = function.getJSONObject("parameters").getJSONObject("properties").getJSONObject("files")
        val text = "$description\n${files.getString("description")}"
        listOf(
            "index.html is required and is the entry page",
            "complete file list of the new version",
            "Omit work_id to create a new work",
        ).forEach { phrase -> assertTrue("missing: $phrase", text.contains(phrase)) }
    }
}
