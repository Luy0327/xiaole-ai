/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.memory.MemorySourceEntity
import ai.xiaole.app.data.repository.memory.MemorySummaryRepository
import ai.xiaole.app.data.repository.memory.MemorySummarySaveResult

internal class MemorySummaryRunner(
    private val summaries: MemorySummaryRepository,
) {
    suspend fun summarize(
        owner: MemoryOwnerKey,
        conversationId: String,
        windowStart: Long,
        windowEnd: Long,
        sources: List<MemorySourceEntity>,
        model: String,
        modelCall: suspend (String) -> String,
    ): MemorySummarySaveResult {
        val bounded = sources
            .asSequence()
            .filter { it.ownerKey == owner.value }
            .take(MAX_SOURCES)
            .toList()
        require(bounded.isNotEmpty()) { "summary needs authorized sources" }
        val raw = modelCall(buildPrompt(bounded))
        val draft = MemoryAssertionParser.parse(raw)
        return summaries.saveDraft(owner, conversationId, windowStart, windowEnd, draft, model)
    }

    fun buildPrompt(sources: List<MemorySourceEntity>): String = buildString {
        appendLine("你是 Xiaole 的长期记忆整理器。只输出一个 JSON 对象，不要输出解释。")
        appendLine("提取会话摘要，以及关于用户的长期断言。")
        appendLine("断言只能是直接事实、稳定偏好、关系、明确约定或边界；必须能从原文找到证据。")
        appendLine("忽略转述、角色扮演、玩笑、假设、临时情绪、未兑现计划、密码/验证码/密钥/证件。")
        appendLine("JSON 格式：")
        appendLine("""{"summary":"...","assertions":[{"subject":"user","dimension":"preference|identity|relationship|schedule|boundary|other","value":"...","polarity":"positive|negative|uncertain","confidence":0.0,"single_value":false,"evidence_source_ids":["..."],"epistemic_stance":"direct_fact"}],"anniversaries":[{"label":"...","confidence":0.0,"evidence_source_ids":["..."]}]}""")
        appendLine("没有可靠断言时 assertions 返回空数组。")
        appendLine("anniversaries 可选、最多 1 条：只有用户原话明确支持、值得以后每年想起的关系里程碑才记录，")
        appendLine("例如第一次告白、确认关系、第一次见面；普通亲密聊天、一次情绪、日常问候、转述旧事都不算。")
        appendLine("label 写 2–48 字名称，confidence 必须达到 0.8，evidence_source_ids 必须引用当前用户原话；")
        appendLine("没有明确里程碑就返回空数组。")
        appendLine("原文：")
        sources.forEach { source ->
            appendLine("<source id=\"${source.sourceId}\" speaker=\"${source.speaker}\">")
            appendLine(source.content.take(MAX_SOURCE_CHARS))
            appendLine("</source>")
        }
    }.trim()

    companion object {
        private const val MAX_SOURCES = 32
        private const val MAX_SOURCE_CHARS = 4_000
    }
}
