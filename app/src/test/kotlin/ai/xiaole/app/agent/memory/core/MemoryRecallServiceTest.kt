package ai.xiaole.app.agent.memory.core

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryFtsStore
import ai.xiaole.app.data.repository.memory.MemoryRepository
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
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
class MemoryRecallServiceTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var repository: MemoryRepository
    private lateinit var recall: MemoryRecallService

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        repository = MemoryRepository(database, sources)
        recall = MemoryRecallService(repository, sources, clock = { 1_000_000_000L })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun retrievesOnlyRelevantChineseFact(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "喜欢上海", "m2" to "住在北京")
        writeFact(sourceIds.getValue("m1"), "用户喜欢上海的生煎")
        writeFact(sourceIds.getValue("m2"), "用户住在北京")

        val result = recall.recall("c1", MemoryOwnerKey.Assistant, "上海")

        assertEquals(listOf("用户喜欢上海的生煎"), result.relevant.map { it.text })
    }

    @Test
    fun rankFusionCanPromoteVectorConsensusOverKeywordOnlyLeader(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "上海地点", "m2" to "上海生煎")
        val keywordLeader = "上海 上海 上海 上海"
        val vectorConsensus = "用户喜欢上海的生煎"
        writeFact(sourceIds.getValue("m1"), keywordLeader)
        writeFact(sourceIds.getValue("m2"), vectorConsensus)
        val recallWithControlledVectors = MemoryRecallService(
            repository = repository,
            sources = sources,
            clock = { 1_000_000_000L },
            vectorEncoder = object : MemoryVectorEncoder {
                override val id = "controlled-test-encoder"

                override fun encode(text: String): FloatArray? = when (text) {
                    "上海", vectorConsensus -> floatArrayOf(1f, 0f)
                    else -> floatArrayOf(0f, 1f)
                }
            },
        )

        val result = recallWithControlledVectors.recall(
            conversationId = "c1",
            owner = MemoryOwnerKey.Assistant,
            query = "上海",
            coreItems = 0,
            coreChars = 0,
            contextItems = 2,
        )

        assertEquals(2, result.trace.keywordCandidateCount)
        assertEquals(1, result.trace.vectorCandidateCount)
        assertEquals(vectorConsensus, result.relevant.first().text)
    }

    @Test
    fun installedLocalSemanticSearchCanRecallWithoutLexicalOverlap(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "我很喜欢手冲咖啡")
        writeFact(sourceIds.getValue("m1"), "用户长期偏好手冲咖啡")
        val localSearch = object : MemoryLocalEmbeddingSearch {
            override suspend fun search(
                owner: MemoryOwnerKey,
                query: String,
                atoms: List<MemoryAtom>,
                limit: Int,
            ): List<Pair<MemoryAtom, Double>>? {
                assertEquals(MemoryOwnerKey.Assistant, owner)
                assertEquals("平时喜欢喝什么", query)
                return atoms.filter { it.representation == "用户长期偏好手冲咖啡" }
                    .map { it to 0.9 }
            }
        }
        val recallWithLocalEmbedding = MemoryRecallService(
            repository = repository,
            sources = sources,
            clock = { 1_000_000_000L },
            localEmbeddingSearch = localSearch,
        )

        val result = recallWithLocalEmbedding.recall(
            conversationId = "c1",
            owner = MemoryOwnerKey.Assistant,
            query = "平时喜欢喝什么",
            coreItems = 0,
            coreChars = 0,
        )

        assertEquals(listOf("用户长期偏好手冲咖啡"), result.relevant.map { it.text })
        assertEquals(1, result.trace.vectorCandidateCount)
    }

    @Test
    fun unavailableLocalModelFallsBackToTheExistingVectorRetriever(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "手冲咖啡")
        writeFact(sourceIds.getValue("m1"), "手冲咖啡")
        val service = recallWithLocalResult(null)

        val result = service.recall("c1", MemoryOwnerKey.Assistant, "平时爱喝什么", coreItems = 0)

        assertEquals(0, result.trace.keywordCandidateCount)
        assertEquals(listOf("手冲咖啡"), result.relevant.map { it.text })
    }

    @Test
    fun emptySemanticResultsDoNotFallBackToHashMatches(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "手冲咖啡")
        writeFact(sourceIds.getValue("m1"), "手冲咖啡")
        val service = recallWithLocalResult(emptyList())

        val result = service.recall("c1", MemoryOwnerKey.Assistant, "平时爱喝什么", coreItems = 0)

        assertEquals(0, result.trace.keywordCandidateCount)
        assertEquals(0, result.trace.vectorCandidateCount)
        assertTrue(result.relevant.isEmpty())
    }

    @Test
    fun factsForgottenDuringInferenceAreRemovedFromCoreKeywordsAndTrace(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "上海偏好", "m2" to "上海经历")
        writeFact(sourceIds.getValue("m1"), "用户喜欢上海生煎")
        writeFact(sourceIds.getValue("m2"), "用户去过上海外滩")
        val first = repository.activeAtoms(MemoryOwnerKey.Assistant).first()
        val entity = database.memoryDao().atom("assistant", first.atomId)!!
        database.memoryDao().updateAtom(entity.copy(pinned = true))
        val service = recallDuringMemoryChange { atoms ->
            atoms.forEach { atom -> assertTrue(repository.forget(atom.owner, atom.atomId, atom.revision)) }
        }

        val result = service.recall("c1", MemoryOwnerKey.Assistant, "上海")

        assertTrue(result.core.isEmpty())
        assertTrue(result.relevant.isEmpty())
        assertTrue(result.trace.selected.isEmpty())
        assertTrue(result.trace.comparisonSelected.isEmpty())
        assertEquals(repository.revision(MemoryOwnerKey.Assistant), result.revision)
    }

    @Test
    fun factsCorrectedDuringInferenceDoNotReturnTheirOldRevision(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "上海偏好")
        writeFact(sourceIds.getValue("m1"), "用户喜欢上海生煎")
        val service = recallDuringMemoryChange { atoms ->
            val atom = atoms.single()
            assertTrue(repository.write(MemoryWriteRequest(
                owner = atom.owner,
                subject = atom.subject,
                predicate = atom.predicate,
                objectText = "用户改为喜欢北京烤鸭",
                representation = "用户改为喜欢北京烤鸭",
                confidence = 0.9,
                operation = MemoryOperation.CORRECT,
                targetAtomId = atom.atomId,
                expectedRevision = atom.revision,
                sourceIds = listOf(sourceIds.getValue("m1")),
            )) is MemoryWriteResult.Committed)
        }

        val result = service.recall("c1", MemoryOwnerKey.Assistant, "上海", coreItems = 0)

        assertTrue(result.relevant.isEmpty())
        assertTrue(result.trace.selected.isEmpty())
        assertEquals(repository.revision(MemoryOwnerKey.Assistant), result.revision)
    }

    private fun recallDuringMemoryChange(change: suspend (List<MemoryAtom>) -> Unit) = MemoryRecallService(
        repository = repository,
        sources = sources,
        clock = { 1_000_000_000L },
        localEmbeddingSearch = object : MemoryLocalEmbeddingSearch {
            override suspend fun search(
                owner: MemoryOwnerKey,
                query: String,
                atoms: List<MemoryAtom>,
                limit: Int,
            ): List<Pair<MemoryAtom, Double>> {
                change(atoms)
                return atoms.map { it to 0.9 }
            }
        },
    )

    private fun recallWithLocalResult(localResult: List<Pair<MemoryAtom, Double>>?) = MemoryRecallService(
        repository = repository,
        sources = sources,
        clock = { 1_000_000_000L },
        localEmbeddingSearch = object : MemoryLocalEmbeddingSearch {
            override suspend fun search(
                owner: MemoryOwnerKey,
                query: String,
                atoms: List<MemoryAtom>,
                limit: Int,
            ) = localResult
        },
        vectorEncoder = object : MemoryVectorEncoder {
            override val id = "fallback-test-encoder"
            override fun encode(text: String) = floatArrayOf(1f, 0f)
        },
    )

    @Test
    fun longerChineseQueryStillMatchesBigramIndex(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "喜欢上海")
        writeFact(sourceIds.getValue("m1"), "用户喜欢上海的生煎")

        val result = recall.recall("c1", MemoryOwnerKey.Assistant, "上海天气")

        assertEquals(listOf("用户喜欢上海的生煎"), result.relevant.map { it.text })
    }

    @Test
    fun skipsWholeFactThatDoesNotFitCharacterBudget(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "喜欢上海")
        writeFact(sourceIds.getValue("m1"), "用户喜欢上海的生煎")

        val result = recall.recall(
            conversationId = "c1",
            owner = MemoryOwnerKey.Assistant,
            query = "上海",
            coreItems = 0,
            coreChars = 0,
            contextChars = 3,
        )

        assertEquals(emptyList<Any>(), result.relevant)
    }

    @Test
    fun characterOwnerCannotReadAssistantMemory(): Unit = runBlocking(Dispatchers.IO) {
        val assistantSources = seedConversation("c1", "a1" to "默认助手记忆")
        writeFact(assistantSources.getValue("a1"), "默认助手的上海偏好")
        val characterSources = seedConversation(
            "c2",
            "c1" to "角色会话",
            roleplayJson = """{"characterId":"char-1"}""",
        )
        writeFact(characterSources.getValue("c1"), "角色的北京偏好", owner = MemoryOwnerKey.character("char-1"))

        val characterResult = recall.recall("c2", MemoryOwnerKey.character("char-1"), "偏好")
        val wrongOwnerResult = recall.recall("c2", MemoryOwnerKey.Assistant, "偏好")

        assertEquals(listOf("角色的北京偏好"), characterResult.relevant.map { it.text })
        assertEquals(emptyList<Any>(), wrongOwnerResult.relevant)
    }

    @Test
    fun routedRecallReturnsExplainableTraceWithoutInjectingTraceMetadata(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedConversation("c1", "m1" to "我和小明的关系是朋友")
        repository.write(
            MemoryWriteRequest(
                owner = MemoryOwnerKey.Assistant,
                subject = "user",
                predicate = "relationship",
                objectText = "朋友",
                representation = "我和小明的关系是朋友",
                confidence = 0.9,
                sourceIds = listOf(sourceIds.getValue("m1")),
                memoryKind = "experience",
                dimension = "relationship_change",
            ),
        )

        val result = recall.recall("c1", MemoryOwnerKey.Assistant, "我和小明的关系")
        val prompt = StructuredMemoryPrompt.build(MemoryOwnerKey.Assistant, writable = true, recall = result)

        assertEquals(MemoryQueryIntent.RELATIONSHIP, result.trace.intent)
        assertEquals(MemoryLayer.RELATIONSHIP, result.trace.orderedLayers.first())
        assertEquals(MemoryLayer.RELATIONSHIP, result.trace.selected.single().layer)
        assertTrue((prompt.systemBlock + prompt.userMessageBlock).contains("我和小明的关系是朋友"))
        assertTrue(!(prompt.systemBlock + prompt.userMessageBlock).contains("RELATIONSHIP"))
    }

    @Test
    fun ownerSearchUsesOnlyTheRequestedRoleAndDoesNotNeedAConversation(): Unit = runBlocking(Dispatchers.IO) {
        val assistantSources = seedConversation("c1", "a1" to "喜欢上海")
        writeFact(assistantSources.getValue("a1"), "用户喜欢上海的生煎")
        val characterSources = seedConversation(
            "c2",
            "c1" to "角色会话",
            roleplayJson = """{"characterId":"char-1"}""",
        )
        writeFact(
            characterSources.getValue("c1"),
            "角色喜欢北京的烤鸭",
            owner = MemoryOwnerKey.character("char-1"),
        )

        val result = recall.recallOwner(MemoryOwnerKey.character("char-1"), "喜欢")

        assertEquals(listOf("角色喜欢北京的烤鸭"), result.relevant.map { it.text })
    }

    @Test
    fun recallCapturesNewMessagesBeforeSearching(): Unit = runBlocking(Dispatchers.IO) {
        insertConversation("c1")
        insertMessage("c1", "m1", 0, "user", "我刚搬到上海")

        recall.recall("c1", MemoryOwnerKey.Assistant, "上海")

        assertEquals(1, database.memoryDao().sourcesForConversation("c1").size)
    }

    private suspend fun writeFact(sourceId: String, text: String, owner: MemoryOwnerKey = MemoryOwnerKey.Assistant) {
        repository.write(
            MemoryWriteRequest(
                owner = owner,
                subject = "user",
                predicate = "fact",
                objectText = text,
                representation = text,
                confidence = 0.9,
                sourceIds = listOf(sourceId),
            ),
        )
    }

    private suspend fun seedConversation(
        conversationId: String,
        vararg messages: Pair<String, String>,
        roleplayJson: String = "",
    ): Map<String, String> {
        insertConversation(conversationId, roleplayJson)
        messages.forEachIndexed { index, (messageId, content) ->
            insertMessage(conversationId, messageId, index, "user", content)
        }
        sources.captureConversation(conversationId)
        val owner = MemoryOwners.forRoleplayJson(roleplayJson)
        return messages.associate { (messageId, _) ->
            messageId to sources.sourceIds(owner, listOf(messageId)).single()
        }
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
