package io.github.luy.xiaoleai.agent.experience

import io.github.luy.xiaoleai.agent.model.catalog.AgentToolSchema
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import org.json.JSONArray
import org.json.JSONObject

/** 模型可见的经验工具：记录、验证、撤回、复用与查询。 */
internal object ExperienceToolCatalog {
    const val WRITE_TOOL_NAME = "experience_write"
    const val LIST_TOOL_NAME = "experience_list"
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
                            .put("enum", JSONArray().put("create").put("verify").put("revoke").put("reuse"))
                            .put("description", "create: save a candidate lesson; verify: mark a tested candidate verified; revoke: withdraw it; reuse: count one adoption of a verified lesson."),
                    )
                    .put("id", JSONObject().put("type", "string").put("description", "Experience id for verify, revoke and reuse."))
                    .put(
                        "statement",
                        JSONObject().put("type", "string").put("maxLength", ExperienceRepository.MAX_TEXT_CHARS)
                            .put("description", "The reusable lesson, one or two sentences. For create."),
                    )
                    .put(
                        "conditions",
                        JSONObject().put("type", "string").put("maxLength", ExperienceRepository.MAX_TEXT_CHARS)
                            .put("description", "When the lesson applies and when it does not. For create."),
                    )
                    .put(
                        "evidence",
                        JSONObject().put("type", "string").put("maxLength", ExperienceRepository.MAX_TEXT_CHARS)
                            .put("description", "Observed evidence: test result, task outcome or user correction. For create and verify."),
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
                        "status",
                        JSONObject().put("type", "string")
                            .put("enum", JSONArray().put("all").put("candidate").put("verified").put("revoked"))
                            .put("description", "Filter by status. Defaults to all."),
                    )
                    .put("limit", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 50))
            )
            .put("required", JSONArray()),
    )

    private val WRITE_DESCRIPTION = """
Record a reusable lesson in the growth library. Use create at the end of a task when something learned would help a later task; new lessons start as candidates. Use verify only after a check or test proves the lesson; use revoke when a counterexample or the user shows it is wrong; use reuse when a verified lesson actually guided this task. Do not store personal data, secrets, one-off facts or guesses without evidence.
    """.trimIndent()

    private val LIST_DESCRIPTION = """
List experience records from the growth library, with their conditions and evidence. Use before starting a similar task to see which verified lessons apply and which candidates still need checking.
    """.trimIndent()
}
