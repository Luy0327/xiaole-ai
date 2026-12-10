/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.util.Log
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.companion.CompanionLifeEventEntity
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository
import ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository
import kotlinx.coroutines.CancellationException
import java.util.UUID

internal data class CompanionLifeEvent(
    val eventId: String,
    val owner: MemoryOwnerKey,
    val kind: String,
    val summary: String,
    val importance: Int,
    val occurredAt: Long,
)

internal class CompanionGrowthRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 默认不写记忆（fail-closed）；需经用户开关的索引请通过 [get] 构造。 */
    private val memoryEventIndexer: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
        CompanionMemoryEventRepository.NO_INDEXING,
) {
    suspend fun add(
        owner: MemoryOwnerKey,
        kind: String,
        summary: String,
        importance: Int = 20,
        occurredAt: Long = clock(),
    ): CompanionLifeEvent? {
        val text = summary.trim()
        if (text.isEmpty()) return null
        val event = CompanionLifeEvent(
            eventId = "life-event-" + UUID.randomUUID(),
            owner = owner,
            kind = kind.take(48),
            summary = text.take(500),
            importance = importance.coerceIn(0, 100),
            occurredAt = occurredAt,
        )
        database.companionGrowthDao().insertEvent(
            CompanionLifeEventEntity(
                eventId = event.eventId,
                ownerKey = owner.value,
                kind = event.kind,
                summary = event.summary,
                importance = event.importance,
                occurredAt = event.occurredAt,
            ),
        )
        indexEventBestEffort(event)
        return event
    }

    private suspend fun indexEventBestEffort(event: CompanionLifeEvent) {
        try {
            memoryEventIndexer(
                event.owner,
                event.eventId,
                event.kind,
                event.summary,
                event.occurredAt,
                event.importance,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Failed to index companion growth event", failure)
        }
    }

    suspend fun recentByKind(
        owner: MemoryOwnerKey,
        kind: String,
        limit: Int = 20,
    ): List<CompanionLifeEvent> = database.companionGrowthDao()
        .recentEventsByKind(owner.value, kind, limit.coerceIn(1, 100))
        .map { row ->
            CompanionLifeEvent(
                eventId = row.eventId,
                owner = MemoryOwnerKey(row.ownerKey),
                kind = row.kind,
                summary = row.summary,
                importance = row.importance,
                occurredAt = row.occurredAt,
            )
        }

    suspend fun recent(owner: MemoryOwnerKey, limit: Int = 20): List<CompanionLifeEvent> =
        database.companionGrowthDao().recentEvents(owner.value, limit.coerceIn(1, 100)).map {
            CompanionLifeEvent(
                eventId = it.eventId,
                owner = MemoryOwnerKey(it.ownerKey),
                kind = it.kind,
                summary = it.summary,
                importance = it.importance,
                occurredAt = it.occurredAt,
            )
        }

    suspend fun recordPlanCompleted(owner: MemoryOwnerKey, title: String): CompanionLifeEvent? =
        add(owner, KIND_PLAN, "完成了：${title.take(80)}", importance = 20)

    suspend fun recordJournal(owner: MemoryOwnerKey): CompanionLifeEvent? =
        add(owner, KIND_JOURNAL, "写下今天的日记", importance = 30)

    suspend fun recordAnniversary(owner: MemoryOwnerKey, label: String): CompanionLifeEvent? =
        add(owner, KIND_ANNIVERSARY, "纪念日：${label.take(80)}", importance = 50)

    companion object {
        private const val TAG = "CompanionGrowthRepository"
        const val KIND_PLAN = "plan_completed"
        const val KIND_JOURNAL = "journal"
        const val KIND_ANNIVERSARY = "anniversary"
        const val KIND_MILESTONE = "milestone"
        const val KIND_RELATIONSHIP = "relationship_change"
        const val KIND_TOGETHER = "together"
        const val KIND_GAME = "game"

        fun get(context: android.content.Context): CompanionGrowthRepository {
            val app = context.applicationContext
            val database = XiaoleDatabase.get(app)
            val policy = CompanionMemoryPolicyRepository(app)
            return CompanionGrowthRepository(
                database = database,
                memoryEventIndexer = CompanionMemoryEventRepository.indexer(database, policy::allows),
            )
        }
    }
}
