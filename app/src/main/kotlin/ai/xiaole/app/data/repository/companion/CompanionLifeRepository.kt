/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.util.Log
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.companion.CompanionDayPlanEntity
import ai.xiaole.app.data.db.companion.CompanionJournalEntity
import ai.xiaole.app.data.db.companion.CompanionLifeStateEntity
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository
import ai.xiaole.app.data.repository.memory.CompanionMemoryPolicyRepository
import androidx.room.withTransaction
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException

internal data class CompanionLifeState(
    val owner: MemoryOwnerKey,
    val energy: Int = 60,
    val mood: Int = 60,
    val sleepState: String = "awake",
    val fatigue: Int = 0,
    val wokeAt: Long = 0L,
    val updatedAt: Long,
)

internal data class CompanionDayPlan(
    val planId: String,
    val owner: MemoryOwnerKey,
    val date: LocalDate,
    val title: String,
    val status: String = "planned",
    val sortOrder: Int,
    val updatedAt: Long,
)

internal data class CompanionJournal(
    val journalId: String,
    val owner: MemoryOwnerKey,
    val kind: String,
    val content: String,
    val occurredAt: Long,
    val createdAt: Long,
)

internal class CompanionLifeRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 默认不写记忆（fail-closed）；需经用户开关的索引请通过 [get] 构造。 */
    private val memoryEventIndexer: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
        CompanionMemoryEventRepository.NO_INDEXING,
) {
    private val dao = database.companionLifeDao()

    suspend fun state(owner: MemoryOwnerKey): CompanionLifeState? =
        dao.state(owner.value)?.toDomain()

    suspend fun ensureState(owner: MemoryOwnerKey): CompanionLifeState {
        state(owner)?.let { return it }
        val now = clock()
        val state = CompanionLifeState(owner = owner, updatedAt = now)
        dao.upsertState(state.toEntity())
        return state
    }

    suspend fun saveState(state: CompanionLifeState): CompanionLifeState {
        val stored = state.copy(updatedAt = clock())
        dao.upsertState(stored.toEntity())
        return stored
    }

    suspend fun plans(owner: MemoryOwnerKey, date: LocalDate): List<CompanionDayPlan> =
        dao.plans(owner.value, date.toString()).map { it.toDomain() }

    suspend fun replacePlans(
        owner: MemoryOwnerKey,
        date: LocalDate,
        plans: List<Pair<String, String>>,
    ): List<CompanionDayPlan> {
        val now = clock()
        val rows = plans.mapIndexed { index, (title, status) ->
            CompanionDayPlanEntity(
                planId = "plan-" + UUID.randomUUID(),
                ownerKey = owner.value,
                planDate = date.toString(),
                title = title,
                status = status,
                sortOrder = index,
                updatedAt = now,
            )
        }
        database.withTransaction {
            dao.deletePlans(owner.value, date.toString())
            rows.forEach { dao.upsertPlan(it) }
        }
        return rows.map { it.toDomain() }
    }

    suspend fun addPlan(owner: MemoryOwnerKey, date: LocalDate, title: String): CompanionDayPlan {
        val existing = dao.plans(owner.value, date.toString())
        val row = CompanionDayPlanEntity(
            planId = "plan-" + UUID.randomUUID(),
            ownerKey = owner.value,
            planDate = date.toString(),
            title = title,
            status = "planned",
            sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1,
            updatedAt = clock(),
        )
        dao.upsertPlan(row)
        return row.toDomain()
    }

    suspend fun updatePlanStatus(
        owner: MemoryOwnerKey,
        date: LocalDate,
        planId: String,
        status: String,
    ): CompanionDayPlan? {
        val row = dao.plans(owner.value, date.toString()).firstOrNull { it.planId == planId }
            ?: return null
        val updated = row.copy(status = status, updatedAt = clock())
        dao.upsertPlan(updated)
        return updated.toDomain()
    }

    suspend fun addJournal(
        owner: MemoryOwnerKey,
        kind: String,
        content: String,
        occurredAt: Long = clock(),
    ): CompanionJournal {
        val now = clock()
        val journal = CompanionJournal(
            journalId = "journal-" + UUID.randomUUID(),
            owner = owner,
            kind = kind,
            content = content,
            occurredAt = occurredAt,
            createdAt = now,
        )
        dao.upsertJournal(
            CompanionJournalEntity(
                journalId = journal.journalId,
                ownerKey = owner.value,
                kind = kind,
                content = content,
                occurredAt = occurredAt,
                createdAt = now,
            ),
        )
        when (kind) {
            KIND_DIARY -> indexJournalBestEffort(journal, KIND_DIARY)
            KIND_DREAM -> indexJournalBestEffort(journal, KIND_DREAM)
        }
        return journal
    }

    private suspend fun indexJournalBestEffort(journal: CompanionJournal, eventType: String) {
        try {
            memoryEventIndexer(
                journal.owner,
                journal.journalId,
                eventType,
                journal.content.take(MAX_MEMORY_EVENT_CONTENT_LENGTH),
                journal.occurredAt,
                JOURNAL_MEMORY_IMPORTANCE,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Failed to index companion journal event", failure)
        }
    }

    suspend fun journals(owner: MemoryOwnerKey, kind: String, limit: Int = 20): List<CompanionJournal> =
        dao.journals(owner.value, kind, limit.coerceIn(1, 100)).map { it.toDomain() }

    private fun CompanionLifeStateEntity.toDomain() = CompanionLifeState(
        owner = MemoryOwnerKey(ownerKey),
        energy = energy,
        mood = mood,
        sleepState = sleepState,
        fatigue = fatigue,
        wokeAt = wokeAt,
        updatedAt = updatedAt,
    )

    private fun CompanionLifeState.toEntity() = CompanionLifeStateEntity(
        ownerKey = owner.value,
        energy = energy.coerceIn(0, 100),
        mood = mood.coerceIn(0, 100),
        sleepState = sleepState,
        fatigue = fatigue.coerceIn(0, 100),
        wokeAt = wokeAt,
        updatedAt = updatedAt,
    )

    private fun CompanionDayPlanEntity.toDomain() = CompanionDayPlan(
        planId = planId,
        owner = MemoryOwnerKey(ownerKey),
        date = LocalDate.parse(planDate),
        title = title,
        status = status,
        sortOrder = sortOrder,
        updatedAt = updatedAt,
    )

    private fun CompanionJournalEntity.toDomain() = CompanionJournal(
        journalId = journalId,
        owner = MemoryOwnerKey(ownerKey),
        kind = kind,
        content = content,
        occurredAt = occurredAt,
        createdAt = createdAt,
    )

    companion object {
        private const val TAG = "CompanionLifeRepository"
        private const val KIND_DIARY = "diary"
        private const val KIND_DREAM = "dream"
        private const val MAX_MEMORY_EVENT_CONTENT_LENGTH = 4_000
        private const val JOURNAL_MEMORY_IMPORTANCE = 30

        fun get(context: android.content.Context): CompanionLifeRepository {
            val app = context.applicationContext
            val database = XiaoleDatabase.get(app)
            val policy = CompanionMemoryPolicyRepository(app)
            return CompanionLifeRepository(
                database = database,
                memoryEventIndexer = CompanionMemoryEventRepository.indexer(database, policy::allows),
            )
        }
    }
}
