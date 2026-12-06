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
    val TOOL_NAMES = setOf(
        "companion_life",
        "companion_plan",
        "companion_journal",
        "companion_together",
        "companion_game",
    )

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
                name = "companion_together",
                description = "记下一次和用户一起做的活动，只做记录和陪伴感，不替用户执行设备操作。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("activity", JSONObject().put("type", "string").put("enum", JSONArray()
                            .put("listen_music").put("walk").put("read").put("watch").put("cook").put("chat")))
                        .put("note", JSONObject().put("type", "string").put("maxLength", 200)))
                    .put("required", JSONArray().put("activity"))
                    .put("additionalProperties", false),
            ),
        )
        tools.put(
            AgentToolSchema.function(
                name = "companion_game",
                description = "和用户玩一局本地小游戏（猜拳），只做本地娱乐，不产生任何外部请求。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("move", JSONObject().put("type", "string").put("enum", JSONArray()
                            .put("rock").put("paper").put("scissors"))))
                    .put("required", JSONArray().put("move"))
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
