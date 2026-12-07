package ai.xiaole.app.agent.companion.together

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** Tool contract for a native activity log, not a device-control or playback API. */
internal object CompanionTogetherToolCatalog {
    const val TOOL_NAME = "companion_together_session"

    /** Permission adapters can allow status reads while treating every state-changing action as a write. */
    fun isWriteAction(args: JSONObject): Boolean =
        args.optString("action").trim().lowercase() in WRITE_ACTIONS

    fun appendTo(tools: JSONArray) {
        tools.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "开始、查看、更新或结束一条本机共同活动记录。模式 voice/watch/work 只表示记录分类；" +
                    "不会拨打电话、启动麦克风/摄像头、播放视频或执行工作。只有 end 会写入一条成长记录。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("action", JSONObject()
                                .put("type", "string")
                                .put("enum", JSONArray(listOf("begin", "status", "update", "end"))))
                            .put("mode", JSONObject()
                                .put("type", "string")
                                .put("enum", JSONArray(listOf("voice", "watch", "work")))
                                .put("description", "begin 时必填。记录模式，不代表真实通话、播放或协作已开始。"))
                            .put("session_id", JSONObject()
                                .put("type", "string")
                                .put("maxLength", 64)
                                .put("description", "update/end 必填；使用 begin/status 返回的会话 ID。"))
                            .put("goal", JSONObject().put("type", "string").put("maxLength", 500)
                                .put("description", "work 模式目标。"))
                            .put("progress", JSONObject().put("type", "string").put("maxLength", 600)
                                .put("description", "work 模式进度，或活动记录备注。"))
                            .put("current_step", JSONObject().put("type", "string").put("maxLength", 360)
                                .put("description", "work 模式当前步骤。"))
                            .put("media_title", JSONObject().put("type", "string").put("maxLength", 180)
                                .put("description", "watch 模式中用户提供的视频/内容标题，不会据此播放。"))
                            .put("position_seconds", JSONObject().put("type", "integer").put("minimum", 0)
                                .put("maximum", 604800).put("description", "watch 模式中用户报告/保存的进度秒数；不是播放器状态。"))
                            .put("note", JSONObject().put("type", "string").put("maxLength", 500)
                                .put("description", "可选活动记录说明；不代表已验证的实际活动结果。")),
                    )
                    .put("required", JSONArray(listOf("action")))
                    .put("additionalProperties", false),
            ),
        )
    }

    private val WRITE_ACTIONS = setOf("begin", "update", "end")
}
