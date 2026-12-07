package ai.xiaole.app.agent.companion.screen

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** Screen metadata handoff for companion collaboration; the executor is wired per run. */
internal object CompanionScreenToolCatalog {
    const val TOOL_NAME = "companion_screen_context"
    val TOOL_NAMES = setOf(TOOL_NAME)

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "读取本次运行中最近一次成功屏幕观察的脱敏宿主元数据；不会重新截图、读取界面文字或返回应用标识。没有有效观察时返回 available=false。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject())
                    .put("additionalProperties", false),
            ),
        )
    }
}
