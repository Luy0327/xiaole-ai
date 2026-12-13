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
    private val routingEnabled: (MemoryOwnerKey) -> Boolean = { true },
    private val beforeRecall: suspend (MemoryOwnerKey) -> Unit = {},
    private val localEmbeddingSearch: MemoryLocalEmbeddingSearch? = null,
    private val vectorEncoder: MemoryVectorEncoder = MemoryHashingVectorEncoder,
) {
    suspend fun recall(
        conversationId: String,
        owner: MemoryOwnerKey,
        query: String,
        coreItems: Int = 4,
        coreChars: Int = DEFAULT_CONTEXT_CHARS,
        contextItems: Int = 4,
        contextChars: Int = DEFAULT_CONTEXT_CHARS,
        intent: MemoryQueryIntent? = null,
    ): MemoryRecallResult {
        if (conversationId.isBlank()) return MemoryRecallResult(emptyList(), emptyList())
        val actualOwner = sources.ownerForConversation(conversationId)
            ?: return MemoryRecallResult(emptyList(), emptyList())
        if (actualOwner != owner) return MemoryRecallResult(emptyList(), emptyList())

        repository.cleanupDeletedConversations()
        sources.captureConversation(conversationId)
        return recallForOwner(owner, query, coreItems, coreChars, contextItems, contextChars, intent)
    }

    suspend fun recallOwner(
        owner: MemoryOwnerKey,
        query: String,
        coreItems: Int = 4,
        coreChars: Int = DEFAULT_CONTEXT_CHARS,
        contextItems: Int = 4,
        contextChars: Int = DEFAULT_CONTEXT_CHARS,
        intent: MemoryQueryIntent? = null,
    ): MemoryRecallResult {
        if (owner.value.isBlank()) return MemoryRecallResult(emptyList(), emptyList())
        repository.cleanupDeletedConversations()
        return recallForOwner(owner, query, coreItems, coreChars, contextItems, contextChars, intent)
    }

    private suspend fun recallForOwner(
        owner: MemoryOwnerKey,
        query: String,
        coreItems: Int,
        coreChars: Int,
        contextItems: Int,
        contextChars: Int,
        intent: MemoryQueryIntent?,
    ): MemoryRecallResult {
        beforeRecall(owner)
        val revision = repository.revision(owner)
        val route = MemoryRecallRouter.route(query, intent)
        val useRoutedRanking = routingEnabled(owner)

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
                        dimension = atom.dimension,
                    )
                },
            maxItems = coreItems.coerceIn(0, MAX_CONTEXT_ITEMS),
            maxChars = coreChars.coerceAtLeast(0),
        )

        val expression = MemoryTokenizer.queryExpression(query)
        if (expression.isBlank() || contextItems <= 0 || contextChars <= 0) {
            return MemoryRecallResult(
                core,
                emptyList(),
                revision,
                MemoryRecallTrace(
                    intent = route.intent,
                    orderedLayers = route.orderedLayers,
                    routingEnabled = useRoutedRanking,
                    selected = core.map { MemoryRecallTraceItem(it.atomId, it.layer, it.score, it.text, it.revision) },
                    comparisonSelected = core.map { MemoryRecallTraceItem(it.atomId, it.layer, it.score, it.text, it.revision) },
                ),
            )
        }
        val coreIds = core.mapTo(mutableSetOf()) { it.atomId }
        val keywordCandidates = repository.searchCandidates(owner, expression, limit = MAX_CANDIDATES)
            .asSequence()
            .filter { candidate ->
                candidate.atom.atomId !in coreIds &&
                    candidate.atom.confidence >= MIN_CONFIDENCE &&
                    candidate.atom.isValidAt(now)
            }
            .sortedWith(compareByDescending<MemoryKeywordCandidate> { it.keywordScore }.thenBy { it.atom.atomId })
            .toList()
        val semanticCandidates = localEmbeddingSearch?.search(
            owner = owner,
            query = query,
            atoms = active,
            limit = VECTOR_CANDIDATES,
        ) ?: MemoryVectorRetriever.search(
            query = query,
            atoms = active,
            limit = VECTOR_CANDIDATES,
            encoder = vectorEncoder,
        )
        val (currentRevision, currentAtoms) = repository.activeSnapshot(owner)
        val currentById = currentAtoms
            .filter { it.confidence >= MIN_CONFIDENCE && it.isValidAt(clock()) }
            .associateBy { it.atomId }
        fun MemoryAtom.isCurrent(): Boolean =
            this.owner == owner && currentById[atomId]?.revision == this.revision
        val currentCore = core.filter { currentById[it.atomId]?.revision == it.revision }
        val currentKeywordCandidates = keywordCandidates.filter { it.atom.isCurrent() }
        val vectorCandidates = semanticCandidates.asSequence()
            .filter { (atom, _) -> atom.atomId !in coreIds && atom.isCurrent() }
            .sortedWith(compareByDescending<Pair<MemoryAtom, Double>> { it.second }.thenBy { it.first.atomId })
            .toList()
        val fusedCandidates = MemoryRankFusion.fuse(
            listOf(
                currentKeywordCandidates.map { it.atom },
                vectorCandidates.map { it.first },
            ),
        )
        val relevantCandidates = fusedCandidates.map { candidate ->
            val atom = candidate.atom
            val ageDays = ((now - atom.updatedAt).coerceAtLeast(0) / MILLIS_PER_DAY)
            RecalledMemory(
                atomId = atom.atomId,
                revision = atom.revision,
                text = atom.representation,
                occurredAt = atom.updatedAt,
                score = MemoryScorer.score(
                    keywordScore = candidate.normalizedScore,
                    ageDays = ageDays,
                    importance = atom.importance,
                    confidence = atom.confidence,
                ),
                confidence = atom.confidence,
                kind = atom.memoryKind,
                dimension = atom.dimension,
            )
        }
        val routedFused = relevantCandidates.map { candidate ->
            candidate.copy(score = candidate.score * route.scoreMultiplier(candidate.layer))
        }
        val unroutedRelevant = selectWithinBudget(
            values = MemoryReranker.rerank(query, relevantCandidates, limit = MAX_CANDIDATES),
            maxItems = contextItems.coerceIn(0, MAX_CONTEXT_ITEMS),
            maxChars = contextChars.coerceAtLeast(0),
        )
        val routedRelevant = selectWithinBudget(
            values = MemoryReranker.rerank(query, routedFused, limit = MAX_CANDIDATES),
            maxItems = contextItems.coerceIn(0, MAX_CONTEXT_ITEMS),
            maxChars = contextChars.coerceAtLeast(0),
        )
        val relevant = if (useRoutedRanking) routedRelevant else unroutedRelevant
        val comparison = if (useRoutedRanking) unroutedRelevant else routedRelevant
        return MemoryRecallResult(
            core = currentCore,
            relevant = relevant,
            revision = currentRevision,
            trace = MemoryRecallTrace(
                intent = route.intent,
                orderedLayers = route.orderedLayers,
                keywordCandidateCount = currentKeywordCandidates.size,
                vectorCandidateCount = vectorCandidates.size,
                routingEnabled = useRoutedRanking,
                selected = (currentCore + relevant).map { MemoryRecallTraceItem(it.atomId, it.layer, it.score, it.text, it.revision) },
                comparisonSelected = (currentCore + comparison).map { MemoryRecallTraceItem(it.atomId, it.layer, it.score, it.text, it.revision) },
            ),
        )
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
    }
}
