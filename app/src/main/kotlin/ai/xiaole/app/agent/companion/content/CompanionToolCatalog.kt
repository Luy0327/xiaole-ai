/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.content

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** 批次 4 的内容能力：把日记、日程写回角色生活，而不是只停留在提示词里。 */
internal object CompanionToolCatalog {
    val TOOL_NAMES = setOf("companion_life", "companion_plan", "companion_journal")

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = "companion_life",
                description = "读取当前角色的生活状态、今日日程、最近日记与梦境。只在需要承接角色生活时使用。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject())
                    .put("additionalProperties", false),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = "companion_plan",
                description = "追加或完成今日日程。add 需要 title；complete 需要 plan_id。日程只是角色自己的生活安排，不是用户的待办。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("action", JSONObject().put("type", "string").put("enum", JSONArray().put("add").put("complete")))
                        .put("title", JSONObject().put("type", "string").put("maxLength", 80))
                        .put("plan_id", JSONObject().put("type", "string")))
                    .put("required", JSONArray().put("action"))
                    .put("additionalProperties", false),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = "companion_journal",
                description = "写下角色今天的日记，可选一段梦境。日记是角色自己的记录，第一人称，不要冒充用户。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("diary", JSONObject().put("type", "string").put("maxLength", 2000))
                        .put("dream", JSONObject().put("type", "string").put("maxLength", 800)))
                    .put("required", JSONArray().put("diary"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
