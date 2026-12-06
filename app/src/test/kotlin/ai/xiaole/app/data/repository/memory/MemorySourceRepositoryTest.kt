package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemorySourceRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var repository: MemorySourceRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MemorySourceRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun capturesUserAndAssistantButSkipsToolRows(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")
        insertMessage("c1", "m2", 1, "assistant", "记住了")
        insertMessage("c1", "m3", 2, "tool", "tool output")

        assertEquals(2, repository.captureConversation("c1"))
        val sources = database.memoryDao().sourcesForConversation("c1")
        assertEquals(listOf("m1", "m2"), sources.map { it.messageId })
        assertEquals(listOf("user", "assistant"), sources.map { it.speaker })
    }

    @Test
    fun repeatedCaptureIsIdempotent(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")

        assertEquals(1, repository.captureConversation("c1"))
        assertEquals(0, repository.captureConversation("c1"))
        assertEquals(1, database.memoryDao().sourcesForConversation("c1").size)
    }

    @Test
    fun editedMessageAddsNewSourceAndSupersedesOld(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")
        repository.captureConversation("c1")

        database.conversationDao().updateMessageContent("c1", "m1", "我喜欢北京")
        assertEquals(1, repository.captureConversation("c1"))

        val sources = database.memoryDao().sourcesForConversation("c1")
        assertEquals(2, sources.size)
        assertEquals(1, sources.count { it.supersededAt == null })
        assertEquals("我喜欢北京", sources.first { it.supersededAt == null }.content)
    }

    @Test
    fun characterConversationUsesCharacterOwner(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1", roleplayJson = """{"characterId":"char-1"}""")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")

        repository.captureConversation("c1")

        val source = database.memoryDao().sourcesForConversation("c1").single()
        assertEquals("character:char-1", source.ownerKey)
    }

    @Test
    fun captureMessageResolvesOneCurrentMessage(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "记住这个")

        val sourceId = repository.captureMessage("c1", "m1")

        assertNotNull(sourceId)
        assertNull(repository.captureMessage("c1", "missing"))
    }

    @Test
    fun captureMessageSupersedesEditedSourceForSameOwner(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我住在上海")
        repository.captureMessage("c1", "m1")
        database.conversationDao().updateMessageContent("c1", "m1", "我住在北京")

        repository.captureMessage("c1", "m1")

        val sources = database.memoryDao().sourcesForConversation("c1")
        assertEquals(2, sources.size)
        assertEquals(1, sources.count { it.supersededAt == null })
        assertEquals("我住在北京", sources.single { it.supersededAt == null }.content)
    }

    @Test
    fun credentialLikeMessageIsNotCapturedAsSource(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我的验证码是 123456")
        insertMessage("c1", "m2", 1, "user", "我喜欢上海生煎")

        repository.captureConversation("c1")

        assertEquals(listOf("m2"), database.memoryDao().sourcesForConversation("c1").map { it.messageId })
    }

    @Test
    fun editAtoBtoAReactivatesOriginalSource(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "A")
        repository.captureConversation("c1")
        database.conversationDao().updateMessageContent("c1", "m1", "B")
        repository.captureConversation("c1")
        database.conversationDao().updateMessageContent("c1", "m1", "A")

        repository.captureConversation("c1")

        val active = database.memoryDao().sourcesForConversation("c1").filter { it.supersededAt == null }
        assertEquals(1, active.size)
        assertEquals("A", active.single().content)
    }

    @Test
    fun chunkedConversationContentIsRestoredBeforeCapture(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        val content = "长".repeat(17_000)
        insertMessage("c1", "m1", 0, "user", content)

        repository.captureConversation("c1")

        val source = database.memoryDao().sourcesForConversation("c1").single()
        assertEquals(content, source.content)
    }

    @Test
    fun changedCharacterBindingCreatesSeparateOwnerSource(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")
        repository.captureConversation("c1")
        database.conversationDao().updateRoleplayJson("c1", """{"characterId":"char-1"}""")

        repository.captureConversation("c1")

        val sources = database.memoryDao().sourcesForConversation("c1")
        assertEquals(2, sources.size)
        assertEquals(setOf("assistant", "character:char-1"), sources.map { it.ownerKey }.toSet())
        assertEquals(2, sources.count { it.supersededAt == null })
    }

    private suspend fun insertConversation(id: String, roleplayJson: String = "") {
        database.conversationDao().insertConversationRow(
            ConversationEntity(
                id = id,
                title = "t",
                thinkingEnabled = false,
                roleplayJson = roleplayJson,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
    }

    private suspend fun insertMessage(
        conversationId: String,
        id: String,
        sortIndex: Int,
        type: String,
        content: String,
    ) {
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = id,
                    conversationId = conversationId,
                    sortIndex = sortIndex,
                    type = type,
                    content = content,
                ),
            ),
        )
    }
}
