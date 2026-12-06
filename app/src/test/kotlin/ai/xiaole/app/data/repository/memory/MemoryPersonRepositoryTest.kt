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
