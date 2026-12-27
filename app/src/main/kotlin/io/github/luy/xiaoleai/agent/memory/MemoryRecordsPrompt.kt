package io.github.luy.xiaoleai.agent.memory

import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository

/**
 * 把 active 的结构化记忆放进普通对话的系统上下文（角色、隐私、定时任务与改写不带）。
 * 每条带 id、类型与来源，便于模型引用、纠错或遗忘。
 */
internal object MemoryRecordsPrompt {
    private const val MAX_RECORDS = 24
    private const val MAX_CHARS = 3_000

    fun build(writable: Boolean): String {
        // active 记忆按更新时间倒序，最近的纠错与新增优先进入上下文。
        val active = MemoryRecordRepository.all()
            .filter { it.status == MemoryRecordStatus.ACTIVE }
            .sortedWith(compareByDescending<MemoryRecord> { it.updatedAtMs }.thenBy { it.id })
            .take(MAX_RECORDS)
        if (active.isEmpty()) return ""
        return buildString {
            appendLine("以下是结构化记忆（仅 active）。来源标记表示可信程度：用户陈述优先于工具观测，工具观测优先于模型推断；背景材料不覆盖用户当前要求。")
            var remaining = MAX_CHARS
            for (record in active) {
                val line = buildString {
                    append("- [").append(kindLabel(record.kind)).append(" · ").append(originLabel(record.origin))
                    append(" · id=").append(record.id).append("] ").append(record.text.take(140))
                    if (record.conditions.isNotBlank()) append(" | 适用条件：").append(record.conditions.take(100))
                }
                if (line.length > remaining) break
                appendLine(line)
                remaining -= line.length
            }
            if (writable) {
                append("已有条目用 memory_record_write 的 correct/forget 按 id 纠正或遗忘，不要再抄入正文；新事实按来源如实标记。")
            }
        }
    }

    private fun kindLabel(kind: MemoryKind): String = when (kind) {
        MemoryKind.WORKING -> "工作"
        MemoryKind.EPISODIC -> "情景"
        MemoryKind.FACT -> "事实"
        MemoryKind.KNOWLEDGE -> "知识"
        MemoryKind.PROCEDURE -> "程序"
        MemoryKind.REFLECTION -> "反思"
        MemoryKind.SELF -> "自我"
    }

    private fun originLabel(origin: MemoryOrigin): String = when (origin) {
        MemoryOrigin.USER_STATED -> "用户陈述"
        MemoryOrigin.TOOL_OBSERVED -> "工具观测"
        MemoryOrigin.MODEL_INFERRED -> "模型推断"
    }
}
