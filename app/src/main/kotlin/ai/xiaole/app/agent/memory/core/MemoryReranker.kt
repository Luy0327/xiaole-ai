/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

/**
 * 轻量 MMR 重排：不依赖向量模型，用词面重叠做多样性惩罚。
 *
 * 目标是避免一次召回里塞进多条几乎同义的事实，把预算留给真正互补的线索。
 * 没有查询词或候选为空时保持原顺序。
 */
internal object MemoryReranker {
    private const val RELEVANCE_WEIGHT = 0.65
    private const val DIVERSITY_WEIGHT = 0.35
    private const val QUERY_OVERLAP_WEIGHT = 0.35

    fun rerank(
        query: String,
        items: List<RecalledMemory>,
        limit: Int,
    ): List<RecalledMemory> {
        if (items.size <= 1 || limit <= 0) return items.take(limit.coerceAtLeast(0))
        val queryTokens = MemoryTokenizer.tokens(query).toSet()
        val tokenCache = items.associate { item ->
            item.atomId to MemoryTokenizer.tokens(item.text).toSet()
        }
        val remaining = items.toMutableList()
        val selected = ArrayList<RecalledMemory>(minOf(limit, items.size))
        val maxScore = items.maxOf { it.score }.takeIf { it > 0.0 } ?: 1.0
        while (selected.size < limit && remaining.isNotEmpty()) {
            var bestIndex = 0
            var bestValue = Double.NEGATIVE_INFINITY
            remaining.forEachIndexed { index, item ->
                val tokens = tokenCache[item.atomId].orEmpty()
                val normalizedScore = (item.score / maxScore).coerceIn(0.0, 1.0)
                val overlap = if (queryTokens.isEmpty()) {
                    0.0
                } else {
                    queryTokens.intersect(tokens).size.toDouble() / queryTokens.size
                }
                val relevance = normalizedScore * (1.0 - QUERY_OVERLAP_WEIGHT) +
                    overlap * QUERY_OVERLAP_WEIGHT
                val similarity = selected.maxOfOrNull { chosen ->
                    jaccard(tokens, tokenCache[chosen.atomId].orEmpty())
                } ?: 0.0
                val value = RELEVANCE_WEIGHT * relevance - DIVERSITY_WEIGHT * similarity
                if (value > bestValue || (value == bestValue && item.score > remaining[bestIndex].score)) {
                    bestValue = value
                    bestIndex = index
                }
            }
            selected += remaining.removeAt(bestIndex)
        }
        return selected
    }

    private fun jaccard(left: Set<String>, right: Set<String>): Double {
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val intersection = left.count { it in right }
        val union = left.size + right.size - intersection
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }
}
