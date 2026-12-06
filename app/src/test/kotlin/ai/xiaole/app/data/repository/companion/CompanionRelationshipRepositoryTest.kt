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
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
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
class CompanionRelationshipRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: CompanionRelationshipRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CompanionRelationshipRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun profileRoundTripKeepsOwnerIsolationAndRevision(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val saved = repository.save(
            CompanionRelationship(
                owner = owner,
                nickname = "阿岚",
                relationLabel = "恋人",
                weight = 140,
            ),
        )
        assertEquals(100, saved.weight)
        assertEquals(1, saved.revision)
        assertEquals("阿岚", repository.get(owner)?.nickname)
        assertEquals(null, repository.get(MemoryOwnerKey.character("c2")))
    }

    @Test
    fun boundaryRoundTripsAndChangesAreLedgered(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val growth = CompanionGrowthRepository(database)
        repository.save(
            CompanionRelationship(owner = owner, relationLabel = "恋人", boundary = "不聊工作细节"),
            growth,
        )
        repository.save(
            CompanionRelationship(owner = owner, relationLabel = "恋人", boundary = "不聊工作细节"),
            growth,
        )
        repository.save(
            CompanionRelationship(owner = owner, relationLabel = "恋人", boundary = "不聊工作细节", weight = 60),
            growth,
        )

        assertEquals("不聊工作细节", repository.get(owner)?.boundary)
        val events = growth.recentByKind(owner, CompanionGrowthRepository.KIND_RELATIONSHIP, 10)
        assertEquals(2, events.size)
        assertTrue(events.any { it.summary.contains("分量") })
    }

    @Test
    fun anniversaryValidationDeduplicatesAndLimits(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        assertEquals(
            AnniversaryAddResult.ADDED,
            repository.addAnniversary(owner, "第一次见面", 3, 14, 0.9, "那天我们第一次见面"),
        )
        assertEquals(
            AnniversaryAddResult.DUPLICATE,
            repository.addAnniversary(owner, "第一次见面", 3, 14, 0.9, "重复"),
        )
        assertEquals(
            AnniversaryAddResult.INVALID,
            repository.addAnniversary(owner, "x", 3, 14, 0.9, "太短"),
        )
        assertEquals(
            AnniversaryAddResult.INVALID,
            repository.addAnniversary(owner, "低置信", 3, 15, 0.5, "证据"),
        )
        assertEquals(
            AnniversaryAddResult.INVALID,
            repository.addAnniversary(owner, "坏日期", 2, 30, 0.9, "证据"),
        )
        assertEquals(1, repository.anniversaries(owner).size)
    }

    @Test
    fun todayAndUpcomingAnniversariesAreResolved(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        repository.addAnniversary(owner, "今天的事", 12, 6, 0.9, "证据")
        repository.addAnniversary(owner, "快到了", 12, 20, 0.9, "证据")
        repository.addAnniversary(owner, "很远", 6, 1, 0.9, "证据")

        val today = LocalDate.of(2026, 12, 6)
        assertEquals(listOf("今天的事"), repository.anniversariesToday(owner, today).map { it.label })
        val upcoming = repository.upcomingAnniversaries(owner, today, withinDays = 30)
        assertTrue(upcoming.any { it.label == "今天的事" })
        assertTrue(upcoming.any { it.label == "快到了" })
        assertTrue(upcoming.none { it.label == "很远" })
    }
}
