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
}
