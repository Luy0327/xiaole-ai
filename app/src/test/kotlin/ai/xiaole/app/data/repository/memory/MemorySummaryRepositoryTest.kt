/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.assertions.MemoryAssertion
import ai.xiaole.app.agent.memory.assertions.MemorySummaryDraft
import ai.xiaole.app.agent.memory.assertions.MemorySummaryRunner
import ai.xiaole.app.agent.memory.assertions.MemoryAnniversaryCandidate
import ai.xiaole.app.agent.memory.assertions.MemorySummaryService
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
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
class MemorySummaryRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var memory: MemoryRepository
    private lateinit var summaries: MemorySummaryRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        memory = MemoryRepository(database, sources)
        summaries = MemorySummaryRepository(database, memory)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun savesReadySummaryAndCommitsAssertion(): Unit = runBlocking(Dispatchers.IO) {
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
                    content = "我喜欢上海的生煎",
                ),
            ),
        )
        sources.captureConversation("c1")
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val draft = MemorySummaryDraft(
            content = "聊了上海生煎。",
            assertions = listOf(
                MemoryAssertion(
                    subject = "user",
                    dimension = "preference",
                    value = "喜欢上海的生煎",
                    confidence = 0.9,
                    evidenceSourceIds = listOf(sourceId),
                    canonicalKey = "user|preference|positive|喜欢上海的生煎",
                ),
            ),
        )

        val saved = summaries.saveDraft(MemoryOwnerKey.Assistant, "c1", 1L, 2L, draft, "test-model")

        assertEquals("ready", saved.summary.state)
        assertEquals(1, saved.committed)
        val atoms = database.memoryDao().activeAtoms("assistant")
        assertEquals(1, atoms.size)
        assertEquals("assertion", atoms.single().memoryKind)
        assertEquals("preference", atoms.single().dimension)
    }

    @Test
    fun repeatedAssertionDoesNotCreateDuplicateActiveFact(): Unit = runBlocking(Dispatchers.IO) {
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
                    content = "我喜欢上海的生煎",
                ),
            ),
        )
        sources.captureConversation("c1")
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val assertion = MemoryAssertion(
            subject = "user",
            dimension = "preference",
            value = "喜欢上海的生煎",
            confidence = 0.9,
            evidenceSourceIds = listOf(sourceId),
            canonicalKey = "user|preference|positive|喜欢上海的生煎",
        )
        val first = MemorySummaryDraft("第一次", listOf(assertion))
        val second = MemorySummaryDraft("第二次", listOf(assertion))

        summaries.saveDraft(MemoryOwnerKey.Assistant, "c1", 1L, 2L, first, "m")
        summaries.saveDraft(MemoryOwnerKey.Assistant, "c1", 3L, 4L, second, "m")

        assertEquals(1, database.memoryDao().activeAtoms("assistant").size)
    }

    @Test
    fun recentSummariesSpansConversationsForOwner(): Unit = runBlocking(Dispatchers.IO) {
        summaries.saveDraft(
            MemoryOwnerKey.Assistant, "c1", 1L, 2L,
            MemorySummaryDraft(content = "第一次总结", assertions = emptyList()), "m",
        )
        summaries.saveDraft(
            MemoryOwnerKey.Assistant, "c2", 3L, 4L,
            MemorySummaryDraft(content = "第二次总结", assertions = emptyList()), "m",
        )
        summaries.saveDraft(
            MemoryOwnerKey.character("other"), "c3", 5L, 6L,
            MemorySummaryDraft(content = "别的角色", assertions = emptyList()), "m",
        )

        val recent = summaries.recentSummaries(MemoryOwnerKey.Assistant, 10)
        assertEquals(2, recent.size)
        assertEquals(setOf("第一次总结", "第二次总结"), recent.map { it.content }.toSet())
    }

    @Test
    fun persistsAnniversaryFromSummaryEvidence(): Unit = runBlocking(Dispatchers.IO) {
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
                    content = "今天我们第一次确认关系。",
                ),
            ),
        )
        sources.captureConversation("c1")
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val relationships = CompanionRelationshipRepository(database)
        val summaryRepository = MemorySummaryRepository(database, memory, relationships)
        val draft = MemorySummaryDraft(
            content = "确认关系。",
            assertions = emptyList(),
            anniversaries = listOf(
                MemoryAnniversaryCandidate("第一次确认关系", 0.9, listOf(sourceId)),
            ),
        )

        summaryRepository.saveDraft(MemoryOwnerKey.Assistant, "c1", 1L, 2L, draft, "test-model")

        val anniversaries = relationships.anniversaries(MemoryOwnerKey.Assistant)
        assertEquals(1, anniversaries.size)
        assertEquals("第一次确认关系", anniversaries.single().label)
    }

    @Test
    fun serviceSummarizesOnlyUnprocessedSourcesOnce(): Unit = runBlocking(Dispatchers.IO) {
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
                    content = "我喜欢上海的生煎",
                ),
            ),
        )
        sources.captureConversation("c1")
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val service = MemorySummaryService(
            database = database,
            sources = sources,
            summaries = summaries,
            runner = MemorySummaryRunner(summaries),
            modelCall = { prompt ->
                assertTrue(prompt.contains(sourceId))
                """{"summary":"聊了生煎。","assertions":[]}"""
            },
        )

        val first = service.summarizeConversation(MemoryOwnerKey.Assistant, "c1", "test-model")
        val second = service.summarizeConversation(MemoryOwnerKey.Assistant, "c1", "test-model")

        assertEquals("ready", first?.summary?.state)
        assertEquals(null, second)
    }

    @Test
    fun runnerCallsModelWithSourceIdsAndPersistsParsedAssertions(): Unit = runBlocking(Dispatchers.IO) {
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
                    content = "我喜欢上海的生煎",
                ),
            ),
        )
        sources.captureConversation("c1")
        val sourceId = sources.sourceIds(MemoryOwnerKey.Assistant, listOf("m1")).single()
        val source = database.memoryDao().source(sourceId)!!
        val runner = MemorySummaryRunner(summaries)

        val result = runner.summarize(
            owner = MemoryOwnerKey.Assistant,
            conversationId = "c1",
            windowStart = 1L,
            windowEnd = 2L,
            sources = listOf(source),
            model = "test-model",
        ) { prompt ->
            assertTrue(prompt.contains(sourceId))
            """{"summary":"聊了生煎。","assertions":[{"subject":"user","dimension":"preference","value":"喜欢上海的生煎","confidence":0.9,"evidence_source_ids":["$sourceId"]}]}"""
        }

        assertEquals("ready", result.summary.state)
        assertEquals(1, result.committed)
        assertEquals(1, database.memoryDao().activeAtoms("assistant").size)
    }
}
