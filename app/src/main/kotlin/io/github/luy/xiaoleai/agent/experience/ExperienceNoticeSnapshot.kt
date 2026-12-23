package io.github.luy.xiaoleai.agent.experience

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 对话中成长提示卡的快照：记录写入/验证/撤回/复用后的状态与摘要。
 * 作为经验工具成功结果的 command 进入消息记录，历史消息可凭它重建卡片。
 */
@Serializable
internal data class ExperienceNoticeSnapshot(
    val id: String,
    val status: String,
    val statement: String,
    val conditions: String = "",
    val reuseCount: Int = 0,
    val action: String,
) {
    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(raw: String?): ExperienceNoticeSnapshot? =
            raw?.let { runCatching { json.decodeFromString<ExperienceNoticeSnapshot>(it) }.getOrNull() }
    }
}
