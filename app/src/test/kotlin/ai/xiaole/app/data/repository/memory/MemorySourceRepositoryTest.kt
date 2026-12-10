package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySourceEntity
import ai.xiaole.app.data.db.memory.MemorySourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun externalSourceKeepsNullOccurredAtAndSurvivesOrphanCleanup(): Unit = runBlocking(Dispatchers.IO) {
        database.memoryDao().insertSource(
            MemorySourceEntity(
                sourceId = "ext-1",
                ownerKey = "assistant",
                sourceType = MemorySourceType.XIAOBU_MEMORY.wire,
                sourceKey = "memory-1",
                conversationId = null,
                messageId = null,
                speaker = "vendor",
                content = "小布记忆内容",
                contentHash = "hash-1",
                occurredAt = null,
                capturedAt = 42L,
            ),
        )

        val stored = database.memoryDao().source("ext-1")
        assertNotNull(stored)
        assertNull(stored!!.occurredAt)
        assertEquals(42L, stored.capturedAt)
        assertEquals("memory-1", stored.sourceKey)
        assertEquals(
            listOf("ext-1"),
            database.memoryDao()
                .sourcesByIdentity("assistant", MemorySourceType.XIAOBU_MEMORY.wire, "memory-1")
                .map { it.sourceId },
        )
        assertTrue(database.memoryDao().orphanSources().isEmpty())
    }

    @Test
    fun companionEventCaptureIsIdempotentAndRejectsMutatingAnEventId(): Unit = runBlocking(Dispatchers.IO) {
        val first = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.character("c1"),
            eventId = "life-event-1",
            eventType = "plan_completed",
            content = "完成了整理书架",
            occurredAt = 10L,
        )
        val replay = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.character("c1"),
            eventId = "life-event-1",
            eventType = "plan_completed",
            content = "完成了整理书架",
            occurredAt = 10L,
        )
        val changed = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.character("c1"),
            eventId = "life-event-1",
            eventType = "plan_completed",
            content = "完成了整理房间",
            occurredAt = 10L,
        )
        val otherOwner = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.character("c2"),
            eventId = "life-event-1",
            eventType = "plan_completed",
            content = "完成了整理书架",
            occurredAt = 10L,
        )

        assertNotNull(first)
        assertEquals(first, replay)
        assertNull(changed)
        assertNotNull(otherOwner)
        assertTrue(first != otherOwner)
        val rows = database.memoryDao().sourcesByIdentity(
            "character:c1",
            "companion_event",
            MemorySourceRepository.sha256("life-event-1"),
        )
        assertEquals(1, rows.size)
        assertEquals("companion_event", rows.single().speaker)
        assertEquals("companion_event", rows.single().sourceType)
        assertEquals("完成了整理书架", rows.single().content)
    }

    @Test
    fun companionEventCaptureRejectsInvalidTypeAndSensitiveOrOversizedContent(): Unit = runBlocking(Dispatchers.IO) {
        val owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant

        assertNull(
            repository.captureCompanionEvent(
                owner = owner,
                eventId = "unknown-1",
                eventType = "unknown",
                content = "A valid short event",
                occurredAt = 10L,
            ),
        )
        assertNull(
            repository.captureCompanionEvent(
                owner = owner,
                eventId = "secret-1",
                eventType = "journal",
                content = "验证码是 123456",
                occurredAt = 10L,
            ),
        )
        assertNull(
            repository.captureCompanionEvent(
                owner = owner,
                eventId = "large-1",
                eventType = "journal",
                content = "x".repeat(4_001),
                occurredAt = 10L,
            ),
        )
        assertTrue(database.memoryDao().sourcesByIdentity(
            "assistant",
            "companion_event",
            MemorySourceRepository.sha256("secret-1"),
        ).isEmpty())
    }

    @Test
    fun companionEventCaptureRejectsExplicitLocationAndStructuredSensitivePayloads(): Unit = runBlocking(Dispatchers.IO) {
        val owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant
        val prohibitedPayloads = listOf(
            "Exact location: 37.421998, -122.084000",
            "Address: 1 Infinite Loop, Cupertino, CA 95014",
            "123 Main Street, Springfield, IL 62704",
            "北京市朝阳区建国路 88 号",
            """{"latitude":37.421998,"longitude":-122.084000}""",
            """{"device":{"device_id":"watch-1","battery_percent":82}}""",
            """{"health":{"heart_rate_bpm":72,"blood_oxygen_percent":98}}""",
            """{"screen":{"window_title":"Private message"}}""",
            """{"image":{"image_uri":"content://private/photo"}}""",
            """{"audio":{"audio_transcript":"Private recording"}}""",
            """{"device":{"name":"Pixel"}}""",
            """{"health":{"steps":1000}}""",
            """{"media":{"uri":"..."}}""",
            """["screen","audio"]""",
            "data:image/png;base64,AAECAwQFBgcICQ==",
            "data:audio/wav;base64,AAECAwQFBgcICQ==",
        )

        prohibitedPayloads.forEachIndexed { index, content ->
            assertNull(
                "Sensitive payload $index must not be captured",
                repository.captureCompanionEvent(
                    owner = owner,
                    eventId = "sensitive-payload-$index",
                    eventType = "journal",
                    content = content,
                    occurredAt = 10L,
                ),
            )
            assertTrue(
                database.memoryDao().sourcesByIdentity(
                    "assistant",
                    "companion_event",
                    MemorySourceRepository.sha256("sensitive-payload-$index"),
                ).isEmpty(),
            )
        }
    }

    @Test
    fun companionEventCaptureKeepsOrdinaryNarrativeJournalContent(): Unit = runBlocking(Dispatchers.IO) {
        val sourceId = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant,
            eventId = "ordinary-narrative-1",
            eventType = "journal",
            content = "After my clinic appointment, I called my friend and felt relieved.",
            occurredAt = 10L,
        )

        assertNotNull(sourceId)

        val bracketedSourceId = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant,
            eventId = "bracketed-note-1",
            eventType = "journal",
            content = "My [1st] choice was a walk.",
            occurredAt = 11L,
        )

        assertNotNull(bracketedSourceId)
    }

    @Test
    fun companionEventCaptureRejectsBlankContent(): Unit = runBlocking(Dispatchers.IO) {
        val owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant

        assertNull(
            repository.captureCompanionEvent(
                owner = owner,
                eventId = "blank-content-1",
                eventType = "journal",
                content = " \n\t ",
                occurredAt = 10L,
            ),
        )
    }

    @Test
    fun companionEventCaptureTrimsContentAndStoresEventMetadata(): Unit = runBlocking(Dispatchers.IO) {
        val eventId = "trimmed-event-1"
        val sourceId = repository.captureCompanionEvent(
            owner = ai.xiaole.app.agent.memory.core.MemoryOwnerKey.Assistant,
            eventId = eventId,
            eventType = "diary",
            content = "  Finished the garden today.  ",
            occurredAt = 10L,
        )
        val source = database.memoryDao().source(requireNotNull(sourceId))

        assertEquals("Finished the garden today.", source?.content)
        assertEquals(MemorySourceRepository.sha256(eventId), source?.sourceKey)
        assertEquals("diary", JSONObject(requireNotNull(source?.metadataJson)).getString("event_type"))
    }

    @Test
    fun sourceIdentityIsScopedByOwnerAndType(): Unit = runBlocking(Dispatchers.IO) {
        fun row(sourceId: String, ownerKey: String, type: MemorySourceType, content: String) =
            MemorySourceEntity(
                sourceId = sourceId,
                ownerKey = ownerKey,
                sourceType = type.wire,
                sourceKey = "shared-key",
                conversationId = null,
                messageId = null,
                speaker = "vendor",
                content = content,
                contentHash = "hash",
                occurredAt = null,
                capturedAt = 1L,
            )

        database.memoryDao().insertSource(row("a", "assistant", MemorySourceType.XIAOBU_MEMORY, "A"))
        database.memoryDao().insertSource(row("b", "character:c1", MemorySourceType.XIAOBU_MEMORY, "B"))
        database.memoryDao().insertSource(row("c", "assistant", MemorySourceType.XIAOBU_ORDER, "C"))

        assertEquals(
            listOf("a"),
            database.memoryDao()
                .sourcesByIdentity("assistant", MemorySourceType.XIAOBU_MEMORY.wire, "shared-key")
                .map { it.sourceId },
        )
        assertEquals(-1L, database.memoryDao().insertSourceIgnore(row("d", "assistant", MemorySourceType.XIAOBU_MEMORY, "A")))
    }

    @Test
    fun conversationCaptureStillStoresConversationIdentity(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我喜欢上海")

        assertEquals(1, repository.captureConversation("c1"))

        val source = database.memoryDao().sourcesForConversation("c1").single()
        assertEquals(MemorySourceType.XIAOLE_CONVERSATION.wire, source.sourceType)
        assertTrue(source.sourceKey.isNotEmpty())
        assertEquals("c1", source.conversationId)
        assertEquals("m1", source.messageId)
        assertNotNull(source.occurredAt)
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
