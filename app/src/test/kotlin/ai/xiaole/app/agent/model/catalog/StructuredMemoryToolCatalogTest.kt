package ai.xiaole.app.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredMemoryToolCatalogTest {
    @Test
    fun writableCatalogContainsSevenTools() {
        val tools = JSONArray()
        StructuredMemoryToolCatalog.appendTo(tools, writable = true)

        assertEquals(
            setOf("memory_search", "memory_source", "memory_navigate", "memory_remember", "memory_note", "memory_forget", "memory_reflect"),
            names(tools),
        )
    }

    @Test
    fun readOnlyCatalogContainsOnlyReadTools() {
        val tools = JSONArray()
        StructuredMemoryToolCatalog.appendTo(tools, writable = false)

        assertEquals(setOf("memory_search", "memory_source", "memory_navigate"), names(tools))
    }

    @Test
    fun schemasDeclareRequiredFieldsAndEnums() {
        val tools = JSONArray()
        StructuredMemoryToolCatalog.appendTo(tools, writable = true)
        val remember = function(tools, "memory_remember")
        val required = remember.getJSONObject("parameters").getJSONArray("required")
        assertEquals(listOf("subject", "predicate", "object", "representation"),
            (0 until required.length()).map(required::getString))

        val forget = function(tools, "memory_forget")
        val forgetRequired = forget.getJSONObject("parameters").getJSONArray("required")
        assertEquals(listOf("atom_id", "expected_revision"),
            (0 until forgetRequired.length()).map(forgetRequired::getString))

        val note = function(tools, "memory_note")
        val noteRequired = note.getJSONObject("parameters").getJSONArray("required")
        assertEquals(listOf("text"), (0 until noteRequired.length()).map(noteRequired::getString))

        val operationEnum = remember.getJSONObject("parameters")
            .getJSONObject("properties").getJSONObject("operation").getJSONArray("enum")
        assertEquals(listOf("add", "correct"), (0 until operationEnum.length()).map(operationEnum::getString))
    }

    @Test
    fun reflectSchemaIsWritableOnlyAndBoundsItsInputs() {
        val writable = JSONArray()
        StructuredMemoryToolCatalog.appendTo(writable, writable = true)
        val reflect = function(writable, "memory_reflect")
        val parameters = reflect.getJSONObject("parameters")
        val properties = parameters.getJSONObject("properties")
        assertEquals(500, properties.getJSONObject("query").getInt("maxLength"))
        assertEquals(240, properties.getJSONObject("focus").getInt("maxLength"))
        assertEquals(180, properties.getJSONObject("time_range").getInt("maxLength"))
        assertEquals(false, parameters.getBoolean("additionalProperties"))

        val readOnly = JSONArray()
        StructuredMemoryToolCatalog.appendTo(readOnly, writable = false)
        assertTrue(names(readOnly).none { it == "memory_reflect" })
    }

    private fun names(tools: JSONArray): Set<String> = (0 until tools.length()).mapTo(mutableSetOf()) { index ->
        tools.getJSONObject(index).getJSONObject("function").getString("name")
    }

    private fun function(tools: JSONArray, name: String): JSONObject =
        (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function") }
            .first { it.getString("name") == name }
}
