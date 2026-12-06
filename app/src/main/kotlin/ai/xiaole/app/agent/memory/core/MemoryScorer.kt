/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

internal object MemoryScorer {
    fun score(
        keywordScore: Double,
        ageDays: Long,
        importance: Int,
        confidence: Double,
    ): Double {
        val normalizedKeyword = keywordScore.coerceAtLeast(0.0).let { it / (1.0 + it) }
        val ageFactor = 1.0 / (1.0 + ageDays.coerceAtLeast(0).toDouble() / DAYS_PER_MONTH)
        val importanceFactor = importance.coerceIn(0, 100) / 100.0
        val confidenceFactor = confidence.coerceIn(0.0, 1.0)
        return (
            KEYWORD_WEIGHT * normalizedKeyword +
                RECENCY_WEIGHT * ageFactor +
                IMPORTANCE_WEIGHT * importanceFactor +
                CONFIDENCE_WEIGHT * confidenceFactor
            ).coerceIn(0.0, 1.0)
    }

    private const val DAYS_PER_MONTH = 30.0
    private const val KEYWORD_WEIGHT = 0.55
    private const val RECENCY_WEIGHT = 0.20
    private const val IMPORTANCE_WEIGHT = 0.15
    private const val CONFIDENCE_WEIGHT = 0.10
}
