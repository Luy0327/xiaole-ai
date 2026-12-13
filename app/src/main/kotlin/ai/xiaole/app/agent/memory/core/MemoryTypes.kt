/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

internal enum class MemoryAtomState { ACTIVE, SUPERSEDED, RETRACTED, ARCHIVED }

internal enum class MemoryOperation { ADD, CORRECT, RETRACT, NO_OP }

internal data class MemoryAtom(
    val atomId: String,
    val owner: MemoryOwnerKey,
    val subject: String,
    val predicate: String,
    val objectText: String,
    val representation: String,
    val confidence: Double,
    val importance: Int,
    val pinned: Boolean,
    val state: MemoryAtomState,
    val revision: Int,
    val factKey: String?,
    val validFrom: Long?,
    val validTo: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val memoryKind: String = "fact",
    val dimension: String = "",
    val canonicalKey: String = "",
    val salience: Double = 0.5,
    val sensitivity: String = "private",
    val durability: String = "normal",
    val reinforcementScore: Double = 0.0,
    val injectionCount: Int = 0,
    val lastInjectedAt: Long? = null,
)

internal data class MemoryEvidence(
    val sourceId: String,
    val start: Int,
    val end: Int,
)

internal data class MemoryWriteRequest(
    val owner: MemoryOwnerKey,
    val subject: String,
    val predicate: String,
    val objectText: String,
    val representation: String,
    val confidence: Double,
    val importance: Int = 50,
    val singleValue: Boolean = false,
    val factKey: String? = null,
    val operation: MemoryOperation = MemoryOperation.ADD,
    val targetAtomId: String? = null,
    val expectedRevision: Int? = null,
    val operationKey: String = "",
    val sourceIds: List<String>,
    val pinned: Boolean = false,
    val memoryKind: String = "fact",
    val dimension: String = "",
    val canonicalKey: String = "",
    val salience: Double = 0.5,
    val sensitivity: String = "private",
    val durability: String = "normal",
    val requireProposal: Boolean = false,
    val evidence: List<MemoryEvidence> = emptyList(),
)

internal sealed interface MemoryWriteResult {
    data class Committed(val atom: MemoryAtom) : MemoryWriteResult
    data class Replayed(val atomId: String, val revision: Int) : MemoryWriteResult
    data class Pending(val proposalId: String) : MemoryWriteResult
    data class Rejected(val code: String, val message: String) : MemoryWriteResult
}

internal data class MemoryRecallRequest(
    val owner: MemoryOwnerKey,
    val query: String,
    val coreItems: Int = 4,
    val coreChars: Int = 6_000,
    val contextItems: Int = 4,
    val contextChars: Int = 6_000,
)

internal data class RecalledMemory(
    val atomId: String,
    val revision: Int,
    val text: String,
    val occurredAt: Long?,
    val score: Double,
    val confidence: Double = 1.0,
    val kind: String = "fact",
    val dimension: String = "",
) {
    val layer: MemoryLayer get() = MemoryLayer.from(kind, dimension)
}

internal interface MemoryLocalEmbeddingSearch {
    suspend fun search(
        owner: MemoryOwnerKey,
        query: String,
        atoms: List<MemoryAtom>,
        limit: Int,
    ): List<Pair<MemoryAtom, Double>>?
}

internal data class MemoryKeywordCandidate(
    val atom: MemoryAtom,
    val keywordScore: Double,
)

internal data class MemoryRecallTraceItem(
    val atomId: String,
    val layer: MemoryLayer,
    val score: Double,
    val text: String = "",
    val revision: Int = 0,
)

internal data class MemoryRecallTrace(
    val intent: MemoryQueryIntent = MemoryQueryIntent.GENERAL,
    val orderedLayers: List<MemoryLayer> = emptyList(),
    val keywordCandidateCount: Int = 0,
    val vectorCandidateCount: Int = 0,
    val routingEnabled: Boolean = false,
    val selected: List<MemoryRecallTraceItem> = emptyList(),
    val comparisonSelected: List<MemoryRecallTraceItem> = emptyList(),
)

internal data class MemoryRecallResult(
    val core: List<RecalledMemory>,
    val relevant: List<RecalledMemory>,
    val revision: Long = 0L,
    val trace: MemoryRecallTrace = MemoryRecallTrace(),
)

internal data class StructuredMemoryContext(
    val systemBlock: String,
    val userMessageBlock: String,
)

internal data class MemoryProposal(
    val proposalId: String,
    val owner: MemoryOwnerKey,
    val payloadJson: String,
    val confidence: Double,
    val createdAt: Long,
)
