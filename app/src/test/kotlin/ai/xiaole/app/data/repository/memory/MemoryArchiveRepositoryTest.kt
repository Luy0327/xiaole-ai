/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
class MemoryArchiveRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var memory: MemoryRepository
    private lateinit var archive: MemoryArchiveRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        memory = MemoryRepository(database, sources)
        archive = MemoryArchiveRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun exportAndImportRoundTripDeduplicates(): Unit = runBlocking(Dispatchers.IO) {
        seedSource()
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val first = memory.write(request("喜欢喝乌龙茶", sourceId))
        val second = memory.write(request("在上海工作", sourceId))
        assertTrue(first is MemoryWriteResult.Committed)
        assertTrue(second is MemoryWriteResult.Committed)

        val exported = archive.export(MemoryOwnerKey.Assistant)
        val json = JSONObject(exported)
        assertEquals(1, json.getInt("version"))
        assertEquals(2, json.getJSONArray("atoms").length())

        val target = MemoryOwnerKey.character("c1")
        val imported = archive.import(target, exported)
        assertEquals(2, imported.imported)
        assertEquals(2, memory.activeAtoms(target).size)

        val again = archive.import(target, exported)
        assertEquals(0, again.imported)
        assertEquals(2, again.skipped)
    }

    @Test
    fun importRejectsUnknownVersionAndInvalidJson(): Unit = runBlocking(Dispatchers.IO) {
        val target = MemoryOwnerKey.Assistant
        val rejectedVersion = runCatching {
            archive.import(target, """{"version":99,"atoms":[]}""")
        }
        assertTrue(rejectedVersion.isFailure)
        val invalid = runCatching { archive.import(target, "not json") }
        assertTrue(invalid.isFailure)
    }

    private suspend fun seedSource() {
        database.conversationDao().insertConversationRow(
            ConversationEntity(id = "c1", title = "t", thinkingEnabled = false, createdAt = 1L, updatedAt = 1L),
        )
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "m1",
                    conversationId = "c1",
                    sortIndex = 0,
                    type = "user",
                    content = "我喜欢喝乌龙茶，也在上海工作",
                ),
            ),
        )
        sources.captureConversation("c1")
    }

    private fun request(text: String, sourceId: String) = MemoryWriteRequest(
        owner = MemoryOwnerKey.Assistant,
        subject = "user",
        predicate = "preference",
        objectText = text,
        representation = text,
        confidence = 0.9,
        sourceIds = listOf(sourceId),
    )
}
