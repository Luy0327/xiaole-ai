package io.github.luy.xiaoleai.agent.memory

import io.github.luy.xiaoleai.agent.model.catalog.AgentToolSchema
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import org.json.JSONArray
import org.json.JSONObject

/** 模型可见的结构化记忆工具：记录、纠错、遗忘与查询。 */
internal object MemoryRecordToolCatalog {
    const val WRITE_TOOL_NAME = "memory_record_write"
    const val LIST_TOOL_NAME = "memory_record_list"
    val names: Set<String> = setOf(WRITE_TOOL_NAME, LIST_TOOL_NAME)

    fun appendSchemas(tools: JSONArray, enabled: (String) -> Boolean) {
        if (enabled(WRITE_TOOL_NAME)) tools.put(writeSchema())
        if (enabled(LIST_TOOL_NAME)) tools.put(listSchema())
    }

    fun writeSchema(): JSONObject = AgentToolSchema.function(
        name = WRITE_TOOL_NAME,
        description = WRITE_DESCRIPTION,
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "action",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("create").put("correct").put("forget"))
                            .put("description", "create: add a record; correct: revise an existing record; forget: stop using it."),
                    )
                    .put("id", JSONObject().put("type", "string").put("description", "Record id for correct and forget, from a previous result or memory_record_list."))
                    .put(
                        "kind",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("working").put("episodic").put("fact").put("knowledge")
                                .put("procedure").put("reflection").put("self"))
                            .put("description", "Memory kind. Required for create."),
                    )
                    .put(
                        "origin",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("user_stated").put("tool_observed").put("model_inferred"))
                            .put("description", "Where the content came from: user_stated only when the user said it, tool_observed when a tool showed it, model_inferred otherwise. Required for create."),
                    )
                    .put(
                        "text",
                        JSONObject().put("type", "string").put("maxLength", MemoryRecordRepository.MAX_TEXT_CHARS)
                            .put("description", "The memory content. Required for create; optional for correct."),
                    )
                    .put(
                        "conditions",
                        JSONObject().put("type", "string").put("maxLength", MemoryRecordRepository.MAX_TEXT_CHARS)
                            .put("description", "When the memory applies or how it was learned. Optional."),
                    ),
            )
            .put("required", JSONArray().put("action")),
    )

    fun listSchema(): JSONObject = AgentToolSchema.function(
        name = LIST_TOOL_NAME,
        description = LIST_DESCRIPTION,
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "kind",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("all").put("working").put("episodic").put("fact")
                                .put("knowledge").put("procedure").put("reflection").put("self"))
                            .put("description", "Filter by kind. Defaults to all."),
                    )
                    .put(
                        "status",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("active").put("forgotten").put("all"))
                            .put("description", "Filter by status. Defaults to active."),
                    )
                    .put("query", JSONObject().put("type", "string").put("maxLength", 120)
                        .put("description", "Only records whose text or conditions contain this text."))
                    .put("limit", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 100)),
            )
            .put("required", JSONArray()),
    )

    private val WRITE_DESCRIPTION = """
Record a structured memory in the unified memory library. Kinds: working (current-task scratch), episodic (events), fact, knowledge, procedure, reflection, self. State the origin truthfully: user_stated only when the user said it, tool_observed when a tool showed it, model_inferred otherwise. Use correct when the user or evidence shows an entry is wrong; correct bumps the revision. Use forget when the entry should stop being used. Long-form notes still belong in MEMORY.md; use these records for items that need to be found, corrected or forgotten individually. Never store secrets or credentials.
    """.trimIndent()

    private val LIST_DESCRIPTION = """
List structured memory records with kind, origin, status and revision. Use before relying on a memory that may be stale, to find the id for a correction, or to audit what was forgotten.
    """.trimIndent()
}
