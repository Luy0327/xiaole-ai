package io.github.luy.xiaoleai.agent.work

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 对话里作品卡片的快照：指向作品创建时的那一版，历史消息因此保留当时交付的版本。
 * 作为工具结果的 command 进入消息记录；标题由界面按 workId 从作品库读取，不放在快照里。
 */
@Serializable
internal data class WorkCardSnapshot(
    val workId: String,
    val versionId: String,
    val version: Int,
) {
    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(raw: String?): WorkCardSnapshot? =
            raw?.let { runCatching { json.decodeFromString<WorkCardSnapshot>(it) }.getOrNull() }
    }
}
