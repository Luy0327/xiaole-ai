/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionGrowthRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: CompanionGrowthRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CompanionGrowthRepository(database, clock = { 1_000L })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun eventsAreOwnerIsolatedAndOrdered(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        repository.add(owner, CompanionGrowthRepository.KIND_MILESTONE, "第一次一起过生日", 80, 10L)
        repository.add(owner, CompanionGrowthRepository.KIND_JOURNAL, "写下今天的日记", 30, 20L)
        repository.add(MemoryOwnerKey.character("c2"), "journal", "别的角色", 30, 30L)

        val events = repository.recent(owner, 10)

        assertEquals(2, events.size)
        assertEquals("写下今天的日记", events.first().summary)
        assertEquals(2, database.companionGrowthDao().eventCount(owner.value))
        assertEquals(1, database.companionGrowthDao().eventCount(MemoryOwnerKey.character("c2").value))
    }

    @Test
    fun helperEventsUseStableKinds(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        repository.recordPlanCompleted(owner, "整理书架")
        repository.recordJournal(owner)
        repository.recordAnniversary(owner, "第一次见面")

        val kinds = repository.recent(owner, 10).map { it.kind }.toSet()
        assertTrue(kinds.contains(CompanionGrowthRepository.KIND_PLAN))
        assertTrue(kinds.contains(CompanionGrowthRepository.KIND_JOURNAL))
        assertTrue(kinds.contains(CompanionGrowthRepository.KIND_ANNIVERSARY))
    }

    @Test
    fun addWritesOwnerScopedExperienceWithEventEvidenceAndReplay(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val eventIndexer = CompanionMemoryEventRepository.indexer(database)
        var indexAttempts = 0
        val indexingRepository = CompanionGrowthRepository(
            database = database,
            clock = { 1_000L },
            memoryEventIndexer = { eventOwner, eventId, eventType, content, occurredAt, importance ->
                indexAttempts++
                eventIndexer(eventOwner, eventId, eventType, content, occurredAt, importance)
            },
        )
        val event = requireNotNull(
            indexingRepository.add(owner, CompanionGrowthRepository.KIND_PLAN, "整理书架", 50, 10L),
        )
        val sources = MemorySourceRepository(database)
        val memory = MemoryRepository(database, sources)
        val atom = memory.activeAtoms(owner).single()

        assertEquals(1, indexAttempts)
        assertEquals(1, database.companionGrowthDao().eventCount(owner.value))
        assertEquals("experience", atom.memoryKind)
        assertEquals("character", atom.subject)
        assertEquals(owner, atom.owner)
        assertEquals(event.kind, atom.predicate)
        assertEquals(event.importance, atom.importance)
        val evidence = memory.evidence(owner, atom.atomId, atom.revision).single()
        val source = requireNotNull(sources.readSource(owner, evidence.sourceId))
        assertEquals(MemorySourceRepository.sha256(event.eventId), source.sourceKey)
        assertEquals("整理书架", source.content)
        assertEquals(event.occurredAt, source.occurredAt ?: -1L)
        assertEquals(0, evidence.start)
        assertEquals(source.content.length, evidence.end)

        val replay = CompanionMemoryEventRepository(memory, sources).record(
            owner,
            event.eventId,
            event.kind,
            event.summary,
            event.occurredAt,
            event.importance,
        )
        assertTrue(replay is MemoryWriteResult.Replayed)
        assertEquals(atom.atomId, (replay as MemoryWriteResult.Replayed).atomId)
        assertEquals(1, memory.activeAtoms(owner).size)
    }

    @Test
    fun indexingFailureDoesNotRollBackGrowthEvent(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val failingRepository = CompanionGrowthRepository(
            database = database,
            clock = { 1_000L },
            memoryEventIndexer = { _, _, _, _, _, _ -> throw IllegalStateException("index failed") },
        )

        val event = failingRepository.add(owner, CompanionGrowthRepository.KIND_PLAN, "完成计划", 30, 10L)

        assertTrue(event != null)
        assertEquals(1, database.companionGrowthDao().eventCount(owner.value))
        assertTrue(MemoryRepository(database, MemorySourceRepository(database)).activeAtoms(owner).isEmpty())
    }
}
