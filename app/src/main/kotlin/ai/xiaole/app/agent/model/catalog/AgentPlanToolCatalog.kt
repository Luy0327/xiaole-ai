package ai.xiaole.app.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject

/** 计划工具与文件/终端同在：长任务先外化步骤，压缩后由摘要重新注入。 */
internal object AgentPlanToolCatalog {
    const val TOOL_NAME = "update_plan"

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                TOOL_NAME,
                "记录或更新当前多步任务的计划，供你在长任务和上下文压缩后继续推进。计划变化时更新整份列表；" +
                    "全部完成时把各项标记为 completed。同时最多一项 in_progress；传空数组表示清空计划。",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "plan",
                                JSONObject()
                                    .put("type", "array")
                                    .put("maxItems", 20)
                                    .put("description", "完整计划列表，每次传整份，不是增量。")
                                    .put(
                                        "items",
                                        JSONObject()
                                            .put("type", "object")
                                            .put(
                                                "properties",
                                                JSONObject()
                                                    .put(
                                                        "step",
                                                        JSONObject().put("type", "string")
                                                            .put("maxLength", 300)
                                                            .put("description", "一句话描述的具体步骤。"),
                                                    )
                                                    .put(
                                                        "status",
                                                        JSONObject().put("type", "string")
                                                            .put(
                                                                "enum",
                                                                JSONArray(listOf("pending", "in_progress", "completed")),
                                                            ),
                                                    ),
                                            )
                                            .put("required", JSONArray(listOf("step", "status")))
                                            .put("additionalProperties", false),
                                    ),
                            )
                            .put(
                                "explanation",
                                JSONObject().put("type", "string").put("maxLength", 500)
                                    .put("description", "可选，一句话说明本次调整计划的原因。"),
                            ),
                    )
                    .put("required", JSONArray(listOf("plan")))
                    .put("additionalProperties", false),
            ),
        )
    }
}
