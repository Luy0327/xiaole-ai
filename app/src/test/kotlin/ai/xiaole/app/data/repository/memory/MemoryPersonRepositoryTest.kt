/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.people.MemoryPerson
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryAtomEntity
import ai.xiaole.app.data.db.memory.MemoryAtomEvidenceEntity
import ai.xiaole.app.agent.memory.core.MemoryAtomState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryPersonRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: MemoryPersonRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MemoryPersonRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun defaultPersonIsCreatedOnceAndUpdatesPreserveCreatedAt(): Unit = runBlocking(Dispatchers.IO) {
        val created = repository.ensureDefault(MemoryOwnerKey.Assistant)
        assertNotNull(repository.get(MemoryOwnerKey.Assistant))
        val createdAt = database.memoryDao().person("assistant")!!.createdAt

        val updated = repository.upsert(
            created.copy(displayName = "小林", addressName = "你", weight = 70),
        )

        assertEquals("小林", updated.displayName)
        assertEquals(70, repository.get(MemoryOwnerKey.Assistant)?.weight)
        assertEquals(created.personId, updated.personId)
        assertEquals(createdAt, database.memoryDao().person("assistant")!!.createdAt)
    }

    @Test
    fun refreshWeightIsAutomaticUnlessManuallyCorrected(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        repository.ensureDefault(owner)
        val dao = database.memoryDao()
        dao.insertAtom(
            MemoryAtomEntity(
                atomId = "atom-1",
                ownerKey = owner.value,
                subject = "user",
                predicate = "preference",
                objectText = "喜欢上海",
                representation = "用户喜欢上海",
                confidence = 0.9,
                importance = 50,
                state = MemoryAtomState.ACTIVE.name.lowercase(),
                revision = 1,
                singleValue = false,
                factKey = null,
                activeSingleKey = null,
                validFrom = null,
                validTo = null,
                pinned = false,
                searchText = "用户 喜欢 上海",
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )
        dao.insertEvidence(
            listOf(
                MemoryAtomEvidenceEntity(
                    atomId = "atom-1",
                    revision = 1,
                    sourceId = "source-1",
                    spanStart = 0,
                    spanEnd = 4,
                    spanHash = "hash",
                    speaker = "user",
                ),
            ),
        )

        val automatic = repository.refreshWeight(owner, now = 1_000L * 86_400_000L)
        assertTrue((automatic?.weight ?: 0) > 0)
        assertEquals("auto", automatic?.weightSource)

        repository.upsert(automatic!!.copy(weight = 90, weightSource = "manual"))
        val preserved = repository.refreshWeight(owner, now = 2_000L * 86_400_000L)
        assertEquals(90, preserved?.weight)
        assertEquals("manual", preserved?.weightSource)
    }

    @Test
    fun returningWeightToAutoRecomputesManualValueAndRemoveDeletesOnlyPersonCard(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val manual = repository.upsert(
            repository.ensureDefault(owner).copy(weight = 95, weightSource = "manual"),
        )

        val reset = repository.returnWeightToAuto(owner, manual.userId, now = 1_000L)

        assertEquals("auto", reset?.weightSource)
        assertEquals(0, reset?.weight)
        assertTrue(repository.remove(owner, manual.userId))
        assertEquals(null, repository.get(owner, manual.userId))
    }

    @Test
    fun mergeKeepsTargetFieldsAndDeletesSource(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        repository.upsert(
            repository.ensureDefault(owner).copy(displayName = "本地", note = "目标备注"),
        )
        repository.upsert(
            MemoryPerson(
                personId = "person-guest",
                owner = owner,
                userId = "guest",
                addressName = "客人称呼",
                relationLabel = "朋友",
                note = "来源备注",
                weight = 80,
                weightBand = "close",
            ),
        )

        val merged = repository.merge(owner, sourceUserId = "guest", targetUserId = "local")

        assertEquals("本地", merged?.displayName)
        assertEquals("客人称呼", merged?.addressName)
        assertEquals("朋友", merged?.relationLabel)
        assertEquals(80, merged?.weight)
        assertTrue(merged?.note.orEmpty().contains("目标备注"))
        assertTrue(merged?.note.orEmpty().contains("来源备注"))
        assertEquals(null, repository.get(owner, "guest"))
        assertEquals(1, repository.people(owner).size)
    }

    @Test
    fun characterPersonIsIsolatedFromAssistant(): Unit = runBlocking(Dispatchers.IO) {
        repository.upsert(
            repository.ensureDefault(MemoryOwnerKey.Assistant).copy(displayName = "助手用户"),
        )
        repository.upsert(
            repository.ensureDefault(MemoryOwnerKey.character("c1")).copy(displayName = "角色用户"),
        )

        assertEquals("助手用户", repository.get(MemoryOwnerKey.Assistant)?.displayName)
        assertEquals("角色用户", repository.get(MemoryOwnerKey.character("c1"))?.displayName)
    }
}
