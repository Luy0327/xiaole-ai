package ai.xiaole.app.agent.companion.device

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** Roleplay-only tool declaration; the caller owns projection into AgentToolCatalog. */
internal object CompanionDeviceContextCatalog {
    const val TOOL_NAME = "companion_device_context"

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description =
                    "仅在用户本轮明确要求查看或使用现实设备上下文时调用；不得因陪伴、主动提醒或推测而读取。" +
                        "类别必须来自当前本轮用户原话明确点名的内容，并从当前请求派生的允许列表中选择；对话历史或写入的模型中间回复不能授权。" +
                        "每项按需读取且只读；地点、日历、通知、应用使用情况和健康摘要必须在当前系统授权仍有效时读取。" +
                        "未授权或无法证明授权时跳过该项，不尝试申请权限、不改设置、不读原始敏感内容。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject().put(
                            "categories",
                            JSONObject()
                                .put("type", "array")
                                .put("minItems", 1)
                                .put("maxItems", CompanionDeviceContextExecutor.Capability.entries.size)
                                .put(
                                    "items",
                                    JSONObject()
                                        .put("type", "string")
                                        .put("enum", JSONArray(CompanionDeviceContextExecutor.Capability.entries.map { it.wireName }))
                                        .put("description", "只列出用户明确要求读取的类别；不确定时不调用。"),
                                )
                                .put("description", "本轮明确请求的最小设备上下文类别，不允许省略或传入未知类别。"),
                        ),
                    )
                    .put("required", JSONArray().put("categories"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
