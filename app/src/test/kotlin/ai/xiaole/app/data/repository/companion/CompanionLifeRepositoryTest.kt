/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.data.db.XiaoleDatabase
import java.time.LocalDate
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
class CompanionLifeRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: CompanionLifeRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CompanionLifeRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun statePlansAndJournalRoundTrip(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val state = repository.ensureState(owner)
        val saved = repository.saveState(state.copy(energy = 42, mood = 73, sleepState = "awake"))

        assertEquals(42, repository.state(owner)?.energy)
        assertEquals(73, saved.mood)

        val date = LocalDate.of(2026, 12, 6)
        val plans = repository.replacePlans(
            owner,
            date,
            listOf("起床" to "done", "午休" to "planned"),
        )
        assertEquals(listOf("起床", "午休"), repository.plans(owner, date).map { it.title })
        assertEquals("done", plans.first().status)

        repository.addJournal(owner, "diary", "今天过得很好", occurredAt = 10L)
        assertEquals("今天过得很好", repository.journals(owner, "diary").single().content)
        assertEquals("diary", repository.journals(owner, "diary").single().kind)
    }

    @Test
    fun characterLifeIsIsolated(): Unit = runBlocking(Dispatchers.IO) {
        repository.saveState(repository.ensureState(MemoryOwnerKey.Assistant).copy(energy = 10))
        repository.saveState(repository.ensureState(MemoryOwnerKey.character("c1")).copy(energy = 90))

        assertEquals(10, repository.state(MemoryOwnerKey.Assistant)?.energy)
        assertEquals(90, repository.state(MemoryOwnerKey.character("c1"))?.energy)
    }

    @Test
    fun diaryAndDreamBecomeDistinctOwnerScopedExperienceMemories(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val eventIndexer = CompanionMemoryEventRepository.indexer(database)
        val indexedEvents = mutableListOf<Triple<String, Long, Int>>()
        val indexingRepository = CompanionLifeRepository(
            database = database,
            clock = { 1_000L },
            memoryEventIndexer = { eventOwner, eventId, eventType, content, occurredAt, importance ->
                indexedEvents += Triple(eventType, occurredAt, importance)
                eventIndexer(eventOwner, eventId, eventType, content, occurredAt, importance)
            },
        )
        val diary = indexingRepository.addJournal(owner, "diary", "今天整理了书架", occurredAt = 10L)
        val dream = indexingRepository.addJournal(owner, "dream", "梦见了海边", occurredAt = 20L)
        val sources = MemorySourceRepository(database)
        val memory = MemoryRepository(database, sources)
        val atoms = memory.activeAtoms(owner)

        assertEquals(2, indexedEvents.size)
        assertEquals(listOf("diary", "dream"), indexedEvents.map { it.first })
        assertEquals(listOf(10L, 20L), indexedEvents.map { it.second })
        assertEquals(listOf(30, 30), indexedEvents.map { it.third })
        assertEquals(2, indexingRepository.journals(owner, "diary").size + indexingRepository.journals(owner, "dream").size)
        assertEquals(setOf("diary", "dream"), atoms.map { it.predicate }.toSet())
        assertTrue(atoms.all { it.memoryKind == "experience" && it.subject != "user" && it.owner == owner })

        listOf(diary, dream).forEach { journal ->
            val atom = atoms.single { it.predicate == journal.kind }
            assertEquals(30, atom.importance)
            val evidence = memory.evidence(owner, atom.atomId, atom.revision).single()
            val source = requireNotNull(sources.readSource(owner, evidence.sourceId))
            assertEquals(MemorySourceRepository.sha256(journal.journalId), source.sourceKey)
            assertEquals(journal.content, source.content)
            assertEquals(journal.occurredAt, source.occurredAt ?: -1L)
            assertEquals(0, evidence.start)
            assertEquals(source.content.length, evidence.end)
        }
    }

    @Test
    fun indexingFailureDoesNotRollBackJournal(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val failingRepository = CompanionLifeRepository(
            database = database,
            clock = { 1_000L },
            memoryEventIndexer = { _, _, _, _, _, _ -> throw IllegalStateException("index failed") },
        )

        val journal = failingRepository.addJournal(owner, "diary", "保存到领域库", occurredAt = 10L)

        assertEquals(journal, failingRepository.journals(owner, "diary").single())
    }
}
