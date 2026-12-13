package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey

internal sealed interface ReflectRef {
    data class Fact(val atomId: String, val revision: Int) : ReflectRef
    data class Event(val sourceId: String, val sourceType: String, val sourceKey: String, val versionHash: String) : ReflectRef
}

internal data class ReflectFactCandidate(
    val ref: ReflectRef.Fact,
    val text: String,
    val updatedAt: Long,
)

internal data class ReflectEventCandidate(
    val ref: ReflectRef.Event,
    val text: String,
    val eventType: String,
    val occurredAt: Long?,
)

internal data class ReflectCandidateSnapshot(
    val owner: MemoryOwnerKey,
    val facts: List<ReflectFactCandidate>,
    val events: List<ReflectEventCandidate>,
    val remoteEventsConsented: Boolean,
    val providerLocal: Boolean,
    val fingerprint: String,
)
