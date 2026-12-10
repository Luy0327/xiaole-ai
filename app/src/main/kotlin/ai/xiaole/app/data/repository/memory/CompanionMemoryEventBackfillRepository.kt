package ai.xiaole.app.data.repository.memory

import android.content.Context
import ai.xiaole.app.agent.companion.creative.CreativeProjectRepository
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.XiaoleDatabase

internal data class MemoryEventBackfillReport(
    val attempted: Int,
    val indexed: Int,
    val rejected: Int,
)

internal class CompanionMemoryEventBackfillRepository(
    context: Context,
    private val database: XiaoleDatabase = XiaoleDatabase.get(context.applicationContext),
) {
    private val appContext = context.applicationContext
    private val policy = CompanionMemoryPolicyRepository(appContext)
    private val events = CompanionMemoryEventRepository.fromDatabase(database, policy::allows)

    suspend fun backfill(owner: MemoryOwnerKey, domain: CompanionMemoryDomain): MemoryEventBackfillReport {
        if (!policy.isEventEnabled(owner, domain)) return MemoryEventBackfillReport(0, 0, 0)
        val candidates = when (domain) {
            CompanionMemoryDomain.LIFE, CompanionMemoryDomain.TOGETHER ->
                database.companionGrowthDao().eventsForOwner(owner.value)
                    .filter { it.kind in domain.eventTypes }
                    .map { row -> Candidate(row.eventId, row.kind, row.summary, row.occurredAt, row.importance) }
            CompanionMemoryDomain.JOURNAL ->
                database.companionLifeDao().journalsForOwner(owner.value)
                    .filter { it.kind in domain.eventTypes }
                    .map { row -> Candidate(row.journalId, row.kind, row.content.take(MAX_EVENT_CHARS), row.occurredAt, JOURNAL_IMPORTANCE) }
            CompanionMemoryDomain.CREATIVE ->
                CreativeProjectRepository(appContext).memoryEvents(owner).map { event ->
                    Candidate(event.eventId, event.eventType, event.content, event.occurredAt, event.importance)
                }
            CompanionMemoryDomain.CORRECTION -> emptyList()
        }
        var indexed = 0
        for (candidate in candidates) {
            val result = events.record(
                owner = owner,
                eventId = candidate.eventId,
                eventType = candidate.eventType,
                content = candidate.content,
                occurredAt = candidate.occurredAt,
                importance = candidate.importance,
            )
            if (result is MemoryWriteResult.Committed || result is MemoryWriteResult.Replayed) indexed++
        }
        return MemoryEventBackfillReport(candidates.size, indexed, candidates.size - indexed)
    }

    private data class Candidate(
        val eventId: String,
        val eventType: String,
        val content: String,
        val occurredAt: Long,
        val importance: Int,
    )

    private companion object {
        const val JOURNAL_IMPORTANCE = 30
        const val MAX_EVENT_CHARS = 4_000
    }
}
