package ai.xiaole.app.agent.imagegen

import ai.xiaole.app.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI 生图与图像编辑统一工具 Schema。
 *
 * 仅在用户在「设置 → AI 生图」启用后注入模型工具列表，避免未配置时占用上下文 Token。
 */
internal object ImageGenToolCatalog {
    const val TOOL_NAME = "generate_image"

    val names: Set<String> = setOf(TOOL_NAME)

    fun appendTo(target: JSONArray) = appendTo(target, includeCharacterModes = false)

    fun appendTo(target: JSONArray, includeCharacterModes: Boolean) {
        val properties = JSONObject()
            .put(
                "prompt",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "description",
                        "详细的图像生成或编辑提示词，描述主体、构图、风格、光影、氛围以及画面中需要精确渲染的文字内容。",
                    ),
            )
            .put(
                "aspect_ratio",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("auto", "1:1", "16:9", "9:16", "4:3", "3:4", "3:2", "2:3")))
                    .put("description", "画面宽高比；未明确指定时传 auto 遵循用户默认设置。"),
            )
            .put(
                "resolution",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("1K", "2K", "4K")))
                    .put("description", "清晰度档位（可选）；未明确要求高分辨率时省略以遵循用户默认配置。"),
            )
            .put(
                "count",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("maximum", 4)
                    .put("description", "生成张数，默认 1，最多 4。"),
            )
            .put(
                "reference_images",
                JSONObject()
                    .put("type", "array")
                    .put("items", JSONObject().put("type", "string"))
                    .put(
                        "description",
                        if (includeCharacterModes) {
                            "用于图生图或编辑的图片列表（可选）。如提供 character_image_mode，必须明确填写 latest_user_image（本会话最近用户附件）或 latest_generated_image（本会话最近成功生成图）；该模式不接受任意路径、远程 URL 或其他资产 ID。普通改图仍可使用已支持的图片引用。"
                        } else {
                            "用于图生图、局部编辑或风格参考的图片列表（可选）。可传 \"latest_user_image\"（引用用户最近发送的图片）、\"latest_generated_image\"（引用本会话最近一次生成的图片）、已生成图片 ID（img_...）或本地图片绝对路径。"
                        },
                    ),
            )
        if (includeCharacterModes) {
            properties.put(
                "character_image_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("selfie", "portrait")))
                    .put("description", "仅角色会话使用：明确生成当前角色的自拍或角色肖像。必须同时显式选择至少一张本会话已授权参考图。"),
            )
        }
        target.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = if (includeCharacterModes) {
                    "使用用户配置的模型生图或改图。角色会话可显式选择 selfie/portrait 模式；必须在 reference_images 中明确提供 latest_user_image 或 latest_generated_image 作为本会话授权参考图，否则不会生成。"
                } else {
                    "使用用户已配置的 AI 生图模型根据提示词生成新图片，或基于参考图进行图像编辑与风格迁移。生成的图片会直接展示在聊天界面中，无需在回复中伪造图片链接。"
                },
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray(listOf("prompt"))),
            ),
        )
    }
}
