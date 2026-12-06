/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository

internal class MemoryRecallService(
    private val repository: MemoryRepository,
    private val sources: MemorySourceRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun recall(
        conversationId: String,
        owner: MemoryOwnerKey,
        query: String,
        coreItems: Int = 4,
        coreChars: Int = DEFAULT_CONTEXT_CHARS,
        contextItems: Int = 4,
        contextChars: Int = DEFAULT_CONTEXT_CHARS,
    ): MemoryRecallResult {
        if (conversationId.isBlank()) return MemoryRecallResult(emptyList(), emptyList())
        val actualOwner = sources.ownerForConversation(conversationId)
            ?: return MemoryRecallResult(emptyList(), emptyList())
        if (actualOwner != owner) return MemoryRecallResult(emptyList(), emptyList())

        repository.cleanupDeletedConversations()
        sources.captureConversation(conversationId)
        val revision = repository.revision(owner)

        val now = clock()
        val active = repository.activeAtoms(owner)
            .filter { it.confidence >= MIN_CONFIDENCE && it.isValidAt(now) }
        val core = selectWithinBudget(
            values = active
                .filter { it.pinned || it.importance >= CORE_IMPORTANCE || it.factKey != null }
                .sortedWith(
                    compareByDescending<MemoryAtom> { it.pinned }
                        .thenByDescending { it.importance }
                        .thenByDescending { it.confidence }
                        .thenByDescending { it.updatedAt },
                )
                .map { atom ->
                    RecalledMemory(
                        atomId = atom.atomId,
                        revision = atom.revision,
                        text = atom.representation,
                        occurredAt = atom.updatedAt,
                        score = 1.0,
                        confidence = atom.confidence,
                        kind = atom.memoryKind,
                    )
                },
            maxItems = coreItems.coerceIn(0, MAX_CONTEXT_ITEMS),
            maxChars = coreChars.coerceAtLeast(0),
        )

        val expression = MemoryTokenizer.queryExpression(query)
        if (expression.isBlank() || contextItems <= 0 || contextChars <= 0) {
            return MemoryRecallResult(core, emptyList(), revision)
        }
        val coreIds = core.mapTo(mutableSetOf()) { it.atomId }
        val relevantCandidates = repository.searchCandidates(owner, expression, limit = MAX_CANDIDATES)
            .asSequence()
            .filter { candidate ->
                candidate.atom.atomId !in coreIds &&
                    candidate.atom.confidence >= MIN_CONFIDENCE &&
                    candidate.atom.isValidAt(now)
            }
            .map { candidate ->
                val ageDays = ((now - candidate.atom.updatedAt).coerceAtLeast(0) / MILLIS_PER_DAY)
                RecalledMemory(
                    atomId = candidate.atom.atomId,
                    revision = candidate.atom.revision,
                    text = candidate.atom.representation,
                    occurredAt = candidate.atom.updatedAt,
                    score = MemoryScorer.score(
                        keywordScore = candidate.keywordScore,
                        ageDays = ageDays,
                        importance = candidate.atom.importance,
                        confidence = candidate.atom.confidence,
                    ),
                    confidence = candidate.atom.confidence,
                    kind = candidate.atom.memoryKind,
                )
            }
            .sortedByDescending { it.score }
            .toList()
        val vectorCandidates = MemoryVectorRetriever.search(
            query = query,
            atoms = active,
            limit = VECTOR_CANDIDATES,
        ).asSequence()
            .filter { (atom, _) -> atom.atomId !in coreIds }
            .filter { (atom, _) -> relevantCandidates.none { it.atomId == atom.atomId } }
            .map { (atom, cosine) ->
                val ageDays = ((now - atom.updatedAt).coerceAtLeast(0) / MILLIS_PER_DAY)
                RecalledMemory(
                    atomId = atom.atomId,
                    revision = atom.revision,
                    text = atom.representation,
                    occurredAt = atom.updatedAt,
                    score = MemoryScorer.score(
                        keywordScore = cosine * VECTOR_SCORE_SCALE,
                        ageDays = ageDays,
                        importance = atom.importance,
                        confidence = atom.confidence,
                    ),
                    confidence = atom.confidence,
                    kind = atom.memoryKind,
                )
            }
            .toList()
        val fused = (relevantCandidates + vectorCandidates)
            .distinctBy { it.atomId }
            .sortedByDescending { it.score }
        val relevant = selectWithinBudget(
            values = MemoryReranker.rerank(query, fused, limit = MAX_CANDIDATES),
            maxItems = contextItems.coerceIn(0, MAX_CONTEXT_ITEMS),
            maxChars = contextChars.coerceAtLeast(0),
        )
        return MemoryRecallResult(core, relevant, revision)
    }

    private fun MemoryAtom.isValidAt(now: Long): Boolean =
        validFrom?.let { it <= now } != false && validTo?.let { it > now } != false

    private fun selectWithinBudget(
        values: List<RecalledMemory>,
        maxItems: Int,
        maxChars: Int,
    ): List<RecalledMemory> {
        if (maxItems == 0 || maxChars == 0) return emptyList()
        val result = ArrayList<RecalledMemory>()
        var chars = 0
        for (item in values) {
            if (result.size >= maxItems) break
            val size = item.text.length
            if (size == 0 || chars + size > maxChars) continue
            result += item
            chars += size
        }
        return result
    }

    companion object {
        private const val MIN_CONFIDENCE = 0.65
        private const val CORE_IMPORTANCE = 80
        private const val MAX_CONTEXT_ITEMS = 16
        private const val MAX_CANDIDATES = 200
        private const val DEFAULT_CONTEXT_CHARS = 6_000
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val VECTOR_CANDIDATES = 20
        private const val VECTOR_SCORE_SCALE = 4.0
    }
}
