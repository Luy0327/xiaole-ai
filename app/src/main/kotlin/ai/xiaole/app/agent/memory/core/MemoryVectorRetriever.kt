/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

/**
 * 纯向量召回：对当前 owner 的活跃事实做余弦相似度搜索，补足 FTS 词面未命中的线索。
 * 结果只作为候选，仍会经过打分、MMR 和上下文预算。
 */
internal object MemoryVectorRetriever {
    private const val MIN_COSINE = 0.12
    private const val MAX_ATOMS = 500

    fun search(
        query: String,
        atoms: List<MemoryAtom>,
        limit: Int,
        encoder: MemoryVectorEncoder = MemoryHashingVectorEncoder,
    ): List<Pair<MemoryAtom, Double>> {
        if (limit <= 0) return emptyList()
        val queryVector = encoder.encode(query) ?: return emptyList()
        return atoms.asSequence()
            .take(MAX_ATOMS)
            .mapNotNull { atom ->
                val vector = encoder.encode(atom.representation) ?: return@mapNotNull null
                val cosine = MemoryVectorMath.cosine(queryVector, vector)
                if (cosine < MIN_COSINE) null else atom to cosine
            }
            .sortedByDescending { it.second }
            .take(limit)
            .toList()
    }
}
