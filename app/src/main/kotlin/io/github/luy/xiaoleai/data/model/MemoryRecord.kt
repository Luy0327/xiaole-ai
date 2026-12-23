package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable

/** 统一记忆的七类。所有类别共用同一套来源、版本与纠错规则。 */
internal enum class MemoryKind(val wire: String) {
    /** 当前任务的临时工作记忆。 */
    WORKING("working"),
    /** 发生过的事情与经历。 */
    EPISODIC("episodic"),
    /** 用户明确或工具观测到的事实。 */
    FACT("fact"),
    /** 知识、概念与参考资料。 */
    KNOWLEDGE("knowledge"),
    /** 做某件事的步骤与方法。 */
    PROCEDURE("procedure"),
    /** 复盘得出的反思与候选经验。 */
    REFLECTION("reflection"),
    /** 小乐对自己的认识。 */
    SELF("self");

    companion object {
        fun fromWire(value: String?): MemoryKind? = entries.firstOrNull { it.wire == value }
    }
}

/** 记忆的来源：用户明确说的、工具观察到的、还是模型推断的。 */
internal enum class MemoryOrigin(val wire: String) {
    USER_STATED("user_stated"),
    TOOL_OBSERVED("tool_observed"),
    MODEL_INFERRED("model_inferred");

    companion object {
        fun fromWire(value: String?): MemoryOrigin? = entries.firstOrNull { it.wire == value }
    }
}

internal enum class MemoryRecordStatus(val wire: String) {
    ACTIVE("active"),
    FORGOTTEN("forgotten");

    companion object {
        fun fromWire(value: String?): MemoryRecordStatus? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * 一条结构化记忆。纠错会改写内容并把 revision 加一；遗忘把状态置为 forgotten，
 * 记录仍保留在库中，供用户查看被遗忘的内容与时间。
 */
@Serializable
internal data class MemoryRecord(
    val id: String,
    val kind: MemoryKind,
    val text: String,
    val conditions: String,
    val origin: MemoryOrigin,
    val sourceConversationId: String?,
    val sourceTaskId: String?,
    val status: MemoryRecordStatus,
    val revision: Int,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
