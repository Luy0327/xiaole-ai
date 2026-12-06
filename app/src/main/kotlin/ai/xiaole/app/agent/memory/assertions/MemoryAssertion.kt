/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import org.json.JSONArray
import org.json.JSONObject

internal data class MemoryAssertion(
    val subject: String,
    val dimension: String,
    val value: String,
    val polarity: String = "positive",
    val confidence: Double = 1.0,
    val singleValue: Boolean = false,
    val evidenceSourceIds: List<String>,
    val canonicalKey: String,
    val epistemicStance: String = "direct_fact",
)

internal data class MemoryAnniversaryCandidate(
    val label: String,
    val confidence: Double,
    val evidenceSourceIds: List<String>,
)

internal data class MemorySummaryDraft(
    val content: String,
    val assertions: List<MemoryAssertion>,
    val anniversaries: List<MemoryAnniversaryCandidate> = emptyList(),
)

internal object MemoryAssertionParser {
    const val MAX_ASSERTIONS = 32
    const val MAX_EVIDENCE = 32
    const val MIN_ANNIVERSARY_CONFIDENCE = 0.8

    fun parse(raw: String): MemorySummaryDraft {
        val payload = JSONObject(extractJsonObject(raw))
        val content = payload.optString("summary").trim()
        require(content.isNotEmpty() && content.length <= 4096) { "summary must be bounded text" }
        val source = payload.optJSONArray("assertions") ?: JSONArray()
        require(source.length() <= MAX_ASSERTIONS) { "too many assertions" }
        val assertions = (0 until source.length()).mapNotNull { index ->
            val item = source.optJSONObject(index) ?: return@mapNotNull null
            parseAssertion(item)
        }
        val anniversaries = parseAnniversaries(payload.optJSONArray("anniversaries"))
        return MemorySummaryDraft(content, assertions, anniversaries)
    }

    private fun parseAnniversaries(source: JSONArray?): List<MemoryAnniversaryCandidate> {
        if (source == null || source.length() == 0) return emptyList()
        // 每轮最多一条，避免模型为了凑数把普通聊天写成纪念日。
        val item = source.optJSONObject(0) ?: return emptyList()
        val label = item.optString("label").trim().replace(Regex("\\s+"), " ")
        val confidence = item.optDouble("confidence", 0.0)
        val evidence = item.optJSONArray("evidence_source_ids") ?: return emptyList()
        val ids = (0 until evidence.length()).mapNotNull { index ->
            evidence.optString(index).trim().takeIf(String::isNotBlank)
        }.distinct()
        if (label.length !in 2..48) return emptyList()
        if (!confidence.isFinite() || confidence < MIN_ANNIVERSARY_CONFIDENCE) return emptyList()
        if (ids.isEmpty() || ids.size > MAX_EVIDENCE) return emptyList()
        return listOf(MemoryAnniversaryCandidate(label, confidence, ids))
    }

    private fun parseAssertion(item: JSONObject): MemoryAssertion? {
        val subject = item.optString("subject").trim()
        val dimension = item.optString("dimension").trim()
        val value = item.optString("value").trim()
        val evidence = item.optJSONArray("evidence_source_ids") ?: return null
        val ids = (0 until evidence.length()).mapNotNull { index ->
            evidence.optString(index).trim().takeIf(String::isNotBlank)
        }.distinct()
        if (subject.isEmpty() || dimension.isEmpty() || value.isEmpty()) return null
        if (subject.length > 512 || dimension.length > 128 || value.length > 4096) return null
        if (ids.isEmpty() || ids.size > MAX_EVIDENCE) return null
        val confidence = item.optDouble("confidence", 1.0)
        if (!confidence.isFinite() || confidence !in 0.0..1.0) return null
        val stance = item.optString("epistemic_stance", "direct_fact")
        if (!MemoryAssertionGate.isDurable(value, stance)) return null
        val polarity = item.optString("polarity", "positive").takeIf {
            it in setOf("positive", "negative", "uncertain")
        } ?: "positive"
        val canonicalKey = buildString {
            append(subject.lowercase())
            append('|')
            append(dimension.lowercase())
            append('|')
            append(polarity)
            append('|')
            append(value.lowercase())
        }
        return MemoryAssertion(
            subject = subject,
            dimension = dimension,
            value = value,
            polarity = polarity,
            confidence = confidence,
            singleValue = item.optBoolean("single_value", false),
            evidenceSourceIds = ids,
            canonicalKey = canonicalKey,
            epistemicStance = stance,
        )
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) return trimmed.substring(start, end + 1)
        }
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        require(start >= 0 && end > start) { "summary response must contain a JSON object" }
        return trimmed.substring(start, end + 1)
    }
}

internal object MemoryAssertionGate {
    private val nonDurableStances = setOf(
        "joke_or_sarcasm", "roleplay", "hypothetical", "third_party_report", "fleeting_mood",
    )
    private val markers = listOf(
        "他说", "她说", "他们说", "别人说", "据说", "听说", "转述", "原话",
        "角色扮演", "扮演", "台词", "剧本里", "设定里",
        "今天有点", "现在有点", "就这一次", "一会儿", "等会儿", "今晚先",
        "打算", "准备", "计划", "考虑", "可能会",
    )

    fun isDurable(value: String, stance: String): Boolean {
        if (stance.lowercase() in nonDurableStances) return false
        if (stance.isBlank()) return true
        return markers.none { value.contains(it) }
    }
}
