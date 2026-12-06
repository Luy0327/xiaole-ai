/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
}
