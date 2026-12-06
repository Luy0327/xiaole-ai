/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.people

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey

internal data class MemoryPerson(
    val personId: String,
    val owner: MemoryOwnerKey,
    val userId: String = "local",
    val displayName: String = "",
    val addressName: String = "",
    val relationLabel: String = "",
    val note: String = "",
    val weight: Int = 0,
    val weightBand: String = "stranger",
    val weightSource: String = "auto",
    val updatedAt: Long = 0L,
)

internal object MemoryPersonCard {
    private const val MAX_CARD_CHARS = 700
    private const val MAX_FACTS = 4

    fun build(person: MemoryPerson, facts: List<String>, maxChars: Int = MAX_CARD_CHARS): String {
        if (person.displayName.isBlank() && person.addressName.isBlank() &&
            person.relationLabel.isBlank() && facts.isEmpty()
        ) {
            return ""
        }
        val lines = ArrayList<String>()
        person.displayName.takeIf(String::isNotBlank)?.let { lines += "名字：${safe(it)}" }
        person.addressName.takeIf(String::isNotBlank)?.let { lines += "称呼：${safe(it)}" }
        person.relationLabel.takeIf(String::isNotBlank)?.let { lines += "关系：${safe(it)}" }
        person.note.takeIf(String::isNotBlank)?.let { lines += "相处：${safe(it)}" }
        lines += "分量：${bandLabel(person.weight, person.weightBand)}"
        val selected = facts.asSequence()
            .map(::safe)
            .filter(String::isNotBlank)
            .distinct()
            .take(MAX_FACTS)
            .toList()
        if (selected.isNotEmpty()) {
            lines += "记得："
            selected.forEach { lines += "- $it" }
        }
        val body = lines.joinToString("\n").take(maxChars.coerceAtLeast(120))
        return "<person_memory>\n$body\n</person_memory>"
    }

    private fun bandLabel(weight: Int, band: String): String = when {
        weight >= 85 -> "刻骨"
        weight >= 65 -> "重要"
        weight >= 45 -> "亲近"
        weight >= 25 -> "熟人"
        weight >= 10 -> "认识"
        weight > 0 -> "路过"
        band == "important" -> "重要"
        band == "close" -> "亲近"
        band == "acquaintance" -> "熟人"
        else -> "还不熟"
    }

    private fun safe(text: String): String = buildString(text.length) {
        text.trim().forEach { character ->
            when (character) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '\r', '\n' -> append(' ')
                else -> append(character)
            }
        }
    }
}
