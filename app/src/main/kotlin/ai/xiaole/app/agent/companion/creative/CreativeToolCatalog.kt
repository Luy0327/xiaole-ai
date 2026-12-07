package ai.xiaole.app.agent.companion.creative

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** Self-contained, local creative shelf tools. Drafting/review is performed by the caller's model. */
internal object CreativeToolCatalog {
    const val TOOL_NAME = "companion_creative"
    val TOOL_NAMES = setOf(TOOL_NAME)

    /** UI/tool policy should expose this shelf only from a roleplay conversation. */
    fun isRoleOwner(ownerValue: String): Boolean =
        ownerValue.startsWith(CHARACTER_OWNER_PREFIX) &&
            ownerValue.removePrefix(CHARACTER_OWNER_PREFIX).isNotBlank()

    /** Only explicit read operations are safe to classify as non-writes. */
    fun isWriteAction(args: JSONObject): Boolean =
        args.optString("action").trim() !in READ_ACTIONS

    private val READ_ACTIONS = setOf("list", "get")
    private const val CHARACTER_OWNER_PREFIX = "character:"

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "管理当前角色自己的本地创作书柜。list/get 读取项目；create 建立项目并提供 request_id；update 修改设定；append 追加已起草并审校的正文片段。create/append 均要求每次写入使用稳定且唯一的 request_id，重试必须复用同一个 id 与相同参数；update 写入前先用 get 取得 version。此工具只保存模型已完成的内容，不会自行起草或审校，也不会访问网络。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject()
                        .put("action", JSONObject()
                            .put("type", "string")
                            .put("enum", JSONArray().put("list").put("get").put("create").put("update").put("append")))
                        .put("project_id", JSONObject().put("type", "string").put("maxLength", 80))
                        .put("offset", JSONObject().put("type", "integer").put("minimum", 0))
                        .put("limit", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 50))
                        .put("title", JSONObject().put("type", "string").put("maxLength", 120))
                        .put("work_type", JSONObject().put("type", "string").put("maxLength", 40))
                        .put("premise", JSONObject().put("type", "string").put("maxLength", 2000))
                        .put("tone", JSONObject().put("type", "string").put("maxLength", 120))
                        .put("point_of_view", JSONObject().put("type", "string").put("maxLength", 80))
                        .put("target_chars", JSONObject().put("type", "integer").put("minimum", 100).put("maximum", 100000))
                        .put("expected_version", JSONObject().put("type", "integer").put("minimum", 1))
                        .put("request_id", JSONObject().put("type", "string").put("maxLength", 80))
                        .put("text", JSONObject().put("type", "string").put("maxLength", 10000)))
                    .put("required", JSONArray().put("action"))
                    .put("additionalProperties", false),
            ),
        )
    }
}
