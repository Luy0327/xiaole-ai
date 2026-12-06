package ai.xiaole.app.agent.tool

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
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
class StructuredMemoryToolExecutorTest {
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
    fun rememberThenSearchReturnsTheFact(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")

        val remembered = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))
        val found = JSONObject(executor.execute("memory_search", JSONObject().put("query", "上海")))

        assertEquals("committed", remembered.getString("state"))
        assertTrue(found.toString(), found.getJSONArray("items").length() > 0)
        assertTrue(found.getJSONArray("items").getJSONObject(0).getString("text").contains("上海的生煎"))
    }

    @Test
    fun noteWritesSoftObservationAndIsRecallable(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")

        val noted = JSONObject(
            executor.execute(
                "memory_note",
                JSONObject().put("text", "用户今天提到最近总是加班"),
            ),
        )
        val found = JSONObject(executor.execute("memory_search", JSONObject().put("query", "加班")))

        assertEquals("committed", noted.getString("state"))
        assertTrue(found.getJSONArray("items").length() > 0)
        assertTrue(found.getJSONArray("items").getJSONObject(0).getString("text").contains("加班"))
        val atom = repository.activeAtoms(MemoryOwnerKey.Assistant).single()
        assertEquals("note", atom.memoryKind)
        assertEquals("transient", atom.durability)
    }

    @Test
    fun experienceKindIsStoredAndSearchableByKind(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")

        val remembered = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "experienced")
            .put("object", "第一次一起去海边")
            .put("representation", "用户第一次一起去海边")
            .put("memory_kind", "experience")))
        assertEquals("committed", remembered.getString("state"))

        val experiences = JSONObject(executor.execute("memory_search", JSONObject()
            .put("query", "海边")
            .put("kind", "experience")))
        assertEquals(1, experiences.getJSONArray("items").length())
        assertEquals("experience", experiences.getJSONArray("items").getJSONObject(0).getString("kind"))

        val facts = JSONObject(executor.execute("memory_search", JSONObject()
            .put("query", "海边")
            .put("kind", "fact")))
        assertEquals(0, facts.getJSONArray("items").length())
    }

    @Test
    fun searchCursorPaginatesAndNavigateFindsRelatedFacts(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")
        executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海生煎"))
        executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海小笼包")
            .put("representation", "用户喜欢上海小笼包"))

        val first = JSONObject(executor.execute("memory_search", JSONObject().put("query", "上海").put("limit", 1)))
        assertEquals(1, first.getJSONArray("items").length())
        val cursor = first.getString("next_cursor")
        val second = JSONObject(executor.execute("memory_search", JSONObject()
            .put("query", "上海").put("limit", 1).put("cursor", cursor)))
        assertEquals(1, second.getJSONArray("items").length())
        assertTrue(second.isNull("next_cursor"))

        val seedAtom = repository.activeAtoms(MemoryOwnerKey.Assistant).first()
        val navigated = JSONObject(executor.execute("memory_navigate", JSONObject().put("atom_id", seedAtom.atomId)))
        assertTrue(navigated.getBoolean("ok"))
        assertTrue(navigated.getJSONArray("items").length() > 0)
    }

    @Test
    fun rememberWithoutCurrentSourceIsRejected(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = false)
        val executor = executor(currentUserMessageId = null)

        val result = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))

        assertEquals("MEMORY_SOURCE_REQUIRED", result.getString("code"))
    }

    @Test
    fun rememberWithoutHandoffIdFallsBackToLatestPersistedUserMessage(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = null)

        val result = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))

        assertEquals("committed", result.getString("state"))
    }

    @Test
    fun rememberCannotUseAssistantMessageAsUserEvidence(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        database.conversationDao().insertMessages(
            listOf(
                ConversationMessageEntity(
                    id = "assistant-1",
                    conversationId = "c1",
                    sortIndex = 1,
                    type = "assistant",
                    content = "Xiaole 猜用户住在上海",
                ),
            ),
        )
        val executor = executor(currentUserMessageId = null)

        val result = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "lives_in")
            .put("object", "上海")
            .put("representation", "用户住在上海")
            .put("source_message_id", "assistant-1")))

        assertEquals("MEMORY_SOURCE_KIND", result.getString("code"))
    }

    @Test
    fun forgetRequiresCurrentRevision(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")
        val remember = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))
        val atomId = remember.getString("atom_id")

        val conflict = JSONObject(executor.execute("memory_forget", JSONObject()
            .put("atom_id", atomId)
            .put("expected_revision", 99)))

        assertEquals("MEMORY_CONFLICT", conflict.getString("code"))
    }

    @Test
    fun roleplayCannotWriteRealityMemory(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1", writable = false)

        val result = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))

        assertEquals("REAL_MEMORY_READ_ONLY", result.getString("code"))
    }

    @Test
    fun retriedToolCallUsesStableOperationKey(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")
        val args = JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")

        val first = JSONObject(executor.execute("memory_remember", args, operationKey = "call-retry-1"))
        val retry = JSONObject(executor.execute("memory_remember", args, operationKey = "call-retry-1"))

        assertEquals(first.getString("atom_id"), retry.getString("atom_id"))
        assertEquals(first.getInt("revision"), retry.getInt("revision"))
        assertEquals(1, repository.activeAtoms(MemoryOwnerKey.Assistant).size)
    }

    @Test
    fun sourceToolReturnsOnlyTheBoundLocalMessage(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")
        val remembered = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎")))

        val source = JSONObject(executor.execute("memory_source", JSONObject()
            .put("atom_id", remembered.getString("atom_id"))
            .put("revision", remembered.getInt("revision"))))

        assertTrue(source.getJSONArray("sources").getJSONObject(0).getString("text").contains("请记住"))
    }

    @Test
    fun retriedForgetToolCallIsIdempotent(): Unit = runBlocking(Dispatchers.IO) {
        addConversation(withUserMessage = true)
        val executor = executor(currentUserMessageId = "m1")
        val remembered = JSONObject(executor.execute("memory_remember", JSONObject()
            .put("subject", "user")
            .put("predicate", "likes")
            .put("object", "上海生煎")
            .put("representation", "用户喜欢上海的生煎"), operationKey = "remember-forget-test"))
        val forgetArgs = JSONObject()
            .put("atom_id", remembered.getString("atom_id"))
            .put("expected_revision", remembered.getInt("revision"))

        val first = JSONObject(executor.execute("memory_forget", forgetArgs, operationKey = "forget-tool-1"))
        val retry = JSONObject(executor.execute("memory_forget", forgetArgs, operationKey = "forget-tool-1"))

        assertTrue(first.optBoolean("ok"))
        assertTrue(retry.optBoolean("ok"))
        assertEquals(0, repository.activeAtoms(MemoryOwnerKey.Assistant).size)
    }

    private fun executor(currentUserMessageId: String?, writable: Boolean = true) =
        StructuredMemoryToolExecutor(
            repository = repository,
            sources = sources,
            contextInfo = StructuredMemoryToolContext(
                conversationId = "c1",
                currentUserMessageId = currentUserMessageId,
                owner = MemoryOwnerKey.Assistant,
                writable = writable,
            ),
        )

    private suspend fun addConversation(withUserMessage: Boolean) {
        database.conversationDao().insertConversationRow(
            ConversationEntity(
                id = "c1",
                title = "t",
                thinkingEnabled = false,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        if (withUserMessage) {
            database.conversationDao().insertMessages(
                listOf(
                    ConversationMessageEntity(
                        id = "m1",
                        conversationId = "c1",
                        sortIndex = 0,
                        type = "user",
                        content = "请记住我喜欢上海生煎",
                    ),
                ),
            )
        }
    }
}
