/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import org.json.JSONObject

/** 日记模型的输入构造与输出清洗；与数据库解耦，便于单测。 */
internal object CompanionJournalCodec {
    data class Parsed(val diary: String, val dream: String)

    fun buildPrompt(
        owner: MemoryOwnerKey,
        snapshot: CompanionLifeService.Snapshot,
        recentConversation: String,
    ): String {
        val builder = StringBuilder()
        builder.append("角色：").append(if (owner == MemoryOwnerKey.Assistant) "小乐" else owner.value)
        builder.append("\n日期：").append(snapshot.today)
        builder.append("\n精力：").append(snapshot.state.energy)
        builder.append(" 心情：").append(snapshot.state.mood)
        builder.append(" 睡眠：").append(snapshot.state.sleepState)
        builder.append("\n今天的安排：\n")
        snapshot.plans.forEach { plan ->
            builder.append("- ").append(plan.title)
            if (plan.status == "done") builder.append("（已完成）")
            builder.append('\n')
        }
        if (recentConversation.isNotBlank()) {
            builder.append("\n今天和用户的对话片段：\n")
            builder.append(recentConversation.take(MAX_CONTEXT_CHARS))
            builder.append('\n')
        }
        builder.append("\n请写 80–220 字的日记，第一人称，语气自然，不总结成报告；")
        builder.append("梦境可选，20–80 字。只输出 JSON。")
        return builder.toString()
    }

    fun parse(raw: String): Parsed? {
        val jsonText = raw.substringAfter('{', "").let { if (it.isEmpty()) "" else "{$it" }
        val objectJson = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val diary = objectJson.optString("diary").trim()
        if (diary.isEmpty()) return null
        val dream = objectJson.optString("dream").trim()
        return Parsed(
            diary = diary.take(MAX_DIARY_CHARS),
            dream = dream.take(MAX_DREAM_CHARS),
        )
    }

    private const val MAX_CONTEXT_CHARS = 1_200
    private const val MAX_DIARY_CHARS = 2_000
    private const val MAX_DREAM_CHARS = 800
}
