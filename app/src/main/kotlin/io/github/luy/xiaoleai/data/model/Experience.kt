package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable

/** 经验的状态：候选（未经证实的反思）、已验证（有证据通过）、已撤回（出现反例或用户撤销）。 */
internal enum class ExperienceStatus(val wire: String) {
    CANDIDATE("candidate"),
    VERIFIED("verified"),
    REVOKED("revoked");

    companion object {
        fun fromWire(value: String?): ExperienceStatus? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * 一条经验记录：经验内容、适用条件、依据、来源与状态。
 * 来源任务/会话用于回到产生它的地方；复用次数记录后续任务采纳它的次数。
 */
@Serializable
internal data class ExperienceRecord(
    val id: String,
    val statement: String,
    val conditions: String,
    val evidence: String,
    val source: String,
    val sourceTaskId: String?,
    val sourceConversationId: String?,
    val status: ExperienceStatus,
    val reuseCount: Int,
    val revision: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
