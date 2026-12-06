package ai.xiaole.app.agent.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryRecallService
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.agent.memory.core.StructuredMemoryPrompt
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StructuredMemoryEndToEndTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var repository: MemoryRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        repository = MemoryRepository(database, sources)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sourceWriteChineseRecallAndPromptProjectionStayOutOfTranscript(): Unit = runBlocking(Dispatchers.IO) {
        val conversationId = "c1"
        val originalPrompt = "你还记得我喜欢什么吗？"
        database.conversationDao().insertConversationRow(
            ConversationEntity(
                id = conversationId,
                title = "t",
                thinkingEnabled = false,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "m1",
                    conversationId = conversationId,
                    sortIndex = 0,
                    type = "user",
                    content = "请记住，我喜欢上海的生煎",
                ),
            ),
        )
        sources.captureConversation(conversationId)
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val written = repository.write(
            MemoryWriteRequest(
                owner = MemoryOwnerKey.Assistant,
                subject = "user",
                predicate = "likes",
                objectText = "上海生煎",
                representation = "用户喜欢上海的生煎",
                confidence = 0.95,
                sourceIds = listOf(sourceId),
            ),
        ) as MemoryWriteResult.Committed

        val result = MemoryRecallService(repository, sources).recall(
            conversationId = conversationId,
            owner = MemoryOwnerKey.Assistant,
            query = "上海",
        )
        val context = StructuredMemoryPrompt.build(MemoryOwnerKey.Assistant, writable = true, recall = result)
        val providerMessages = StructuredMemoryPrompt.attachToCurrentUserMessage(
            org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", originalPrompt)),
            context.userMessageBlock,
        )
        val modelPrompt = providerMessages.getJSONObject(0).getString("content")
        val persistedMessages = database.conversationDao().memoryMessages(conversationId)

        assertEquals(written.atom.atomId, result.relevant.single().atomId)
        assertTrue(modelPrompt.startsWith(originalPrompt))
        assertTrue(modelPrompt.contains("<xiaole_structured_memory>"))
        assertTrue(modelPrompt.contains("用户喜欢上海的生煎"))
        assertFalse(persistedMessages.any { it.content.contains("<xiaole_structured_memory>") })
        assertEquals("请记住，我喜欢上海的生煎", persistedMessages.single().content)
    }
}
