/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.relationships

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionRelationship
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import java.time.LocalDate

/** 关系档案与纪念日的只读提示块；数字分量只用于内部排序，不念给模型当人设。 */
internal object CompanionRelationshipPrompt {
    fun build(
        relationship: CompanionRelationship?,
        todayAnniversaries: List<String>,
        upcomingAnniversaries: List<String>,
    ): String {
        val hasProfile = relationship != null && !relationship.isBlank
        if (!hasProfile && todayAnniversaries.isEmpty() && upcomingAnniversaries.isEmpty()) {
            return ""
        }
        val builder = StringBuilder()
        builder.append("<relationship_memory>\n")
        relationship?.takeIf { !it.isBlank }?.let { profile ->
            profile.nickname.takeIf(String::isNotBlank)?.let {
                builder.append("称呼: ").append(escape(it)).append('\n')
            }
            profile.relationLabel.takeIf(String::isNotBlank)?.let {
                builder.append("关系: ").append(escape(it)).append('\n')
            }
            profile.userBirthday.takeIf(String::isNotBlank)?.let {
                builder.append("生日: ").append(escape(it)).append('\n')
            }
            profile.interaction.takeIf(String::isNotBlank)?.let {
                builder.append("相处方式: ").append(escape(it)).append('\n')
            }
            profile.boundary.takeIf(String::isNotBlank)?.let {
                builder.append("关系边界: ").append(escape(it)).append('\n')
            }
            profile.extra.takeIf(String::isNotBlank)?.let {
                builder.append("补充: ").append(escape(it)).append('\n')
            }
        }
        if (todayAnniversaries.isNotEmpty()) {
            builder.append("今天的纪念日:\n")
            todayAnniversaries.forEach { builder.append("- ").append(escape(it)).append('\n') }
        }
        if (upcomingAnniversaries.isNotEmpty()) {
            builder.append("临近的纪念日:\n")
            upcomingAnniversaries.forEach { builder.append("- ").append(escape(it)).append('\n') }
        }
        builder.append("</relationship_memory>")
        return builder.toString()
    }

    internal fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\n", " ")

    internal fun describe(anniversary: ai.xiaole.app.data.repository.companion.CompanionAnniversary, today: LocalDate): String {
        val month = anniversary.month.toString().padStart(2, '0')
        val day = anniversary.day.toString().padStart(2, '0')
        val suffix = if (anniversary.month == today.monthValue && anniversary.day == today.dayOfMonth) {
            "（今天）"
        } else {
            ""
        }
        return "$month-$day ${anniversary.label}$suffix"
    }
}

internal object CompanionRelationshipRuntime {
    suspend fun systemBlock(context: android.content.Context, owner: MemoryOwnerKey): String {
        val repository = CompanionRelationshipRepository.get(context.applicationContext)
        val today = LocalDate.now()
        val relationship = repository.get(owner)
        val todayItems = repository.anniversariesToday(owner, today)
            .map { CompanionRelationshipPrompt.describe(it, today) }
        val upcoming = repository.upcomingAnniversaries(owner, today)
            .filterNot { it.month == today.monthValue && it.day == today.dayOfMonth }
            .take(5)
            .map { CompanionRelationshipPrompt.describe(it, today) }
        return CompanionRelationshipPrompt.build(relationship, todayItems, upcoming)
    }
}
