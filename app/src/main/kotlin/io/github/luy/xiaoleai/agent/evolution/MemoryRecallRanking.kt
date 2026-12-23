package io.github.luy.xiaoleai.agent.evolution

import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import kotlinx.serialization.Serializable

/** 记忆召回的排序策略：baseline 是当前在线逻辑，candidate 是实验室候选。 */
@Serializable
internal enum class MemoryRankingPolicy(val wire: String) {
    BASELINE("baseline"),
    CANDIDATE("candidate");

    companion object {
        fun fromWire(value: String?): MemoryRankingPolicy = entries.firstOrNull { it.wire == value } ?: BASELINE
    }
}

/**
 * 记忆召回的纯排序函数，不读写存储：
 * - BASELINE：全部 active 按更新时间倒序（当前线上逻辑）。
 * - CANDIDATE：先按记忆类型重要性（事实/自我 > 程序/知识 > 情景 > 反思 > 工作），
 *   再按来源可信度（用户陈述 > 工具观测 > 模型推断），同类同源再按更新时间倒序。
 */
internal object MemoryRecallRanking {
    fun select(records: List<MemoryRecord>, policy: MemoryRankingPolicy, limit: Int): List<MemoryRecord> {
        if (limit <= 0) return emptyList()
        val active = records.filter { it.status == MemoryRecordStatus.ACTIVE }
        val ordered = when (policy) {
            MemoryRankingPolicy.BASELINE -> active.sortedWith(
                compareByDescending<MemoryRecord> { it.updatedAtMs }.thenBy { it.id },
            )
            MemoryRankingPolicy.CANDIDATE -> active.sortedWith(
                compareBy<MemoryRecord> { kindPriority(it.kind) }
                    .thenBy { originPriority(it.origin) }
                    .thenByDescending { it.updatedAtMs }
                    .thenBy { it.id },
            )
        }
        return ordered.take(limit)
    }

    private fun kindPriority(kind: MemoryKind): Int = when (kind) {
        MemoryKind.FACT, MemoryKind.SELF -> 0
        MemoryKind.PROCEDURE, MemoryKind.KNOWLEDGE -> 1
        MemoryKind.EPISODIC -> 2
        MemoryKind.REFLECTION -> 3
        MemoryKind.WORKING -> 4
    }

    private fun originPriority(origin: MemoryOrigin): Int = when (origin) {
        MemoryOrigin.USER_STATED -> 0
        MemoryOrigin.TOOL_OBSERVED -> 1
        MemoryOrigin.MODEL_INFERRED -> 2
    }
}
