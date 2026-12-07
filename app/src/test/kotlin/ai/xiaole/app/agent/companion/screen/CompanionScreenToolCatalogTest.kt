package ai.xiaole.app.agent.companion.screen

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionScreenToolCatalogTest {
    @Test
    fun exposesNoArgumentReadOnlyScreenContextTool() {
        val tools = JSONArray()
        CompanionScreenToolCatalog.appendTo(tools)

        assertEquals(1, tools.length())
        assertTrue(CompanionScreenToolCatalog.TOOL_NAMES.contains("companion_screen_context"))
        val function = tools.getJSONObject(0).getJSONObject("function")
        assertEquals("companion_screen_context", function.getString("name"))
        val parameters = function.getJSONObject("parameters")
        assertEquals("object", parameters.getString("type"))
        assertFalse(parameters.getJSONObject("properties").keys().hasNext())
        assertEquals(false, parameters.getBoolean("additionalProperties"))
    }
}
