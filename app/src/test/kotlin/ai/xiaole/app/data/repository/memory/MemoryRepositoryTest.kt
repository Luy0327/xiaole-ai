package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryOperation
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.agent.memory.core.RecalledMemory
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryFtsStore
import ai.xiaole.app.agent.memory.core.MemoryTokenizer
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
class MemoryRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sourceRepository: MemorySourceRepository
    private lateinit var repository: MemoryRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sourceRepository = MemorySourceRepository(database)
        repository = MemoryRepository(database, sourceRepository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun commitsFactWithEvidenceAndRevision(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")

        val result = repository.write(request(sourceIds, objectText = "上海"))

        val committed = result as MemoryWriteResult.Committed
        assertEquals(1, committed.atom.revision)
        assertEquals("上海", committed.atom.objectText)
        assertEquals(1, repository.evidence(owner(), committed.atom.atomId, 1).size)
        val fts = MemoryFtsStore(database)
        assertEquals(
            listOf(committed.atom.atomId),
            fts.search(MemoryTokenizer.queryExpression("上海"), 10).map { it.atomId },
        )
    }

    @Test
    fun lowConfidenceBecomesPendingProposal(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")

        val result = repository.write(request(sourceIds, confidence = 0.5))

        assertTrue(result is MemoryWriteResult.Pending)
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
        assertEquals(1, repository.pendingProposals(owner()).size)
    }

    @Test
    fun sensitiveCredentialIsRejected(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")

        val result = repository.write(request(sourceIds, objectText = "验证码 123456"))

        assertEquals("SENSITIVE_MEMORY", (result as MemoryWriteResult.Rejected).code)
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
    }

    @Test
    fun chineseCredentialTermsInSubjectAreRejected(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")

        val result = repository.write(
            request(sourceIds, objectText = "hunter2").copy(
                subject = "密码",
                representation = "用户保存了它",
            ),
        )

        assertEquals("SENSITIVE_MEMORY", (result as MemoryWriteResult.Rejected).code)
    }

    @Test
    fun correctingSingleValueFactKeepsSlotAndIncrementsRevision(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val first = repository.write(
            request(sourceIds.take(1), objectText = "上海", singleValue = true, factKey = "user.city"),
        ) as MemoryWriteResult.Committed

        val second = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                singleValue = true,
                factKey = "user.city",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = first.atom.revision,
            ),
        ) as MemoryWriteResult.Committed

        assertEquals(first.atom.atomId, second.atom.atomId)
        assertEquals(2, second.atom.revision)
        assertEquals(listOf("北京"), repository.activeAtoms(owner()).map { it.objectText })
    }

    @Test
    fun addDoesNotSilentlyOverwriteExistingSingleValueFact(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        repository.write(request(sourceIds.take(1), objectText = "上海", singleValue = true, factKey = "user.city"))

        val result = repository.write(
            request(sourceIds.drop(1), objectText = "北京", singleValue = true, factKey = "user.city"),
        )

        assertEquals("MEMORY_FACT_CONFLICT", (result as MemoryWriteResult.Rejected).code)
        assertEquals(listOf("上海"), repository.activeAtoms(owner()).map { it.objectText })
    }

    @Test
    fun addingSingleValueCannotReuseFactKeyOfExistingActiveFact(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        repository.write(request(sourceIds.take(1), objectText = "上海", factKey = "user.city"))

        val result = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                singleValue = true,
                factKey = "user.city",
            ),
        )

        assertEquals("MEMORY_FACT_CONFLICT", (result as MemoryWriteResult.Rejected).code)
        assertEquals(1, repository.activeAtoms(owner()).size)
    }

    @Test
    fun correctionRequiresMatchingRevision(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val first = repository.write(request(sourceIds.take(1), objectText = "上海")) as MemoryWriteResult.Committed

        val conflict = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = 99,
            ),
        )
        assertEquals("MEMORY_CONFLICT", (conflict as MemoryWriteResult.Rejected).code)

        val corrected = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = 1,
            ),
        ) as MemoryWriteResult.Committed
        assertEquals(2, corrected.atom.revision)
        assertEquals("北京", corrected.atom.objectText)
    }

    @Test
    fun correctionPreservesPinnedAndImportance(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val first = repository.write(
            request(sourceIds.take(1)).copy(importance = 90, pinned = true),
        ) as MemoryWriteResult.Committed

        val corrected = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = first.atom.revision,
            ),
        ) as MemoryWriteResult.Committed

        assertTrue(corrected.atom.pinned)
        assertEquals(90, corrected.atom.importance)
    }

    @Test
    fun correctionCannotChangeSubjectOrPredicate(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val first = repository.write(request(sourceIds.take(1))) as MemoryWriteResult.Committed

        val result = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = first.atom.revision,
            ).copy(predicate = "works_at"),
        )

        assertEquals("MEMORY_TARGET_MISMATCH", (result as MemoryWriteResult.Rejected).code)
    }

    @Test
    fun retractedFactCannotBeRestoredByCorrection(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val first = repository.write(request(sourceIds.take(1))) as MemoryWriteResult.Committed
        assertTrue(repository.forget(owner(), first.atom.atomId, first.atom.revision, "forget-before-correct"))

        val result = repository.write(
            request(
                sourceIds.drop(1),
                objectText = "北京",
                operation = MemoryOperation.CORRECT,
                targetAtomId = first.atom.atomId,
                expectedRevision = first.atom.revision + 1,
                operationKey = "correct-after-forget",
            ),
        )

        assertEquals("MEMORY_CONFLICT", (result as MemoryWriteResult.Rejected).code)
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
    }

    @Test
    fun forgetRetractsAndRemovesFromRecall(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        val atom = (repository.write(request(sourceIds, objectText = "上海")) as MemoryWriteResult.Committed).atom

        assertTrue(repository.forget(owner(), atom.atomId, atom.revision))

        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
        assertEquals("RETRACTED", repository.atom(owner(), atom.atomId)?.state?.name)
        val fts = MemoryFtsStore(database)
        assertEquals(emptyList<Any>(), fts.search(MemoryTokenizer.queryExpression("上海"), 10))
    }

    @Test
    fun retractOrphanedKeepsFactsWithOtherEvidence(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        val atom = (repository.write(request(sourceIds, objectText = "上海")) as MemoryWriteResult.Committed).atom

        database.memoryDao().deleteSources(listOf(sourceIds[0]))
        assertEquals(0, repository.retractOrphaned(owner(), setOf(sourceIds[0])))
        assertTrue(repository.activeAtoms(owner()).isNotEmpty())

        database.memoryDao().deleteSources(listOf(sourceIds[1]))
        assertEquals(1, repository.retractOrphaned(owner(), setOf(sourceIds[1])))
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
        assertEquals("RETRACTED", repository.atom(owner(), atom.atomId)?.state?.name)
    }

    @Test
    fun cleanupDeletedConversationsRetractsOrphans(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        repository.write(request(sourceIds, objectText = "上海"))
        database.conversationDao().deleteConversation("c1")

        assertEquals(1, repository.cleanupDeletedConversations())
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
    }

    @Test
    fun cleanupDeletedMessageRetractsFactsBackedOnlyByThatMessage(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        repository.write(request(listOf(sourceIds[1]), objectText = "上海"))
        database.conversationDao().deleteMessagesFrom("c1", 1)

        assertEquals(1, repository.cleanupDeletedConversations())
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
    }

    @Test
    fun cleanupDeletedMessageAlsoRemovesSupersededEvidence(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        repository.write(request(sourceIds, objectText = "上海"))
        database.conversationDao().updateMessageContent("c1", "m1", "已编辑")
        sourceRepository.captureConversation("c1")
        database.conversationDao().deleteMessagesFrom("c1", 0)

        assertEquals(1, repository.cleanupDeletedConversations())
        assertEquals(emptyList<Any>(), repository.activeAtoms(owner()))
    }

    @Test
    fun recordsInjectionAuditForRecalledAtoms(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        repository.write(request(sourceIds, objectText = "上海"))
        val atom = repository.activeAtoms(owner()).single()

        repository.recordInjections(
            owner = owner(),
            conversationId = "c1",
            query = "上海",
            core = listOf(
                RecalledMemory(atom.atomId, atom.revision, atom.representation, atom.updatedAt, 1.0),
            ),
            relevant = emptyList(),
        )

        val entries = repository.recentInjections(owner(), 5)
        assertEquals(1, entries.size)
        assertEquals("core", entries.single().kind)
        assertTrue(entries.single().text.contains("上海"))
        assertEquals(1, repository.injectionCountSince(owner(), 0L))
    }

    @Test
    fun lowConfidenceWriteBecomesProposalAndCanBeAcceptedOrRejected(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")

        val pending = repository.write(request(sourceIds, objectText = "杭州", confidence = 0.5))
        assertTrue(pending is MemoryWriteResult.Pending)
        val proposal = repository.pendingProposals(owner()).single()

        val accepted = repository.acceptProposal(owner(), proposal.proposalId)
        assertTrue(accepted is MemoryWriteResult.Committed)
        assertTrue(repository.pendingProposals(owner()).isEmpty())
        assertEquals(
            "用户住在杭州",
            repository.activeAtoms(owner()).single { it.objectText == "杭州" }.representation,
        )

        val second = repository.write(request(sourceIds, objectText = "苏州", confidence = 0.4))
        assertTrue(second is MemoryWriteResult.Pending)
        val secondProposal = repository.pendingProposals(owner()).single()
        assertTrue(repository.rejectProposal(owner(), secondProposal.proposalId))
        assertTrue(repository.pendingProposals(owner()).isEmpty())
        assertTrue(repository.activeAtoms(owner()).none { it.objectText == "苏州" })
    }

    @Test
    fun retryWithSameOperationKeyReturnsOriginalReceipt(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        val request = request(sourceIds, operationKey = "call-stable-1")

        val first = repository.write(request) as MemoryWriteResult.Committed
        val retry = repository.write(request) as MemoryWriteResult.Replayed

        assertEquals(first.atom.atomId, retry.atomId)
        assertEquals(first.atom.revision, retry.revision)
        assertEquals(1, repository.activeAtoms(owner()).size)
    }

    @Test
    fun retryWithChangedPayloadAndSameOperationKeyIsRejected(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1", "m2")
        repository.write(request(sourceIds.take(1), operationKey = "call-stable-2"))

        val result = repository.write(
            request(sourceIds.drop(1), objectText = "北京", operationKey = "call-stable-2"),
        )

        assertEquals("MEMORY_OPERATION_CONFLICT", (result as MemoryWriteResult.Rejected).code)
        assertEquals(1, repository.activeAtoms(owner()).size)
    }

    @Test
    fun forgetRetryWithSameOperationKeyIsIdempotent(): Unit = runBlocking(Dispatchers.IO) {
        val sourceIds = seedSources("m1")
        val atom = (repository.write(request(sourceIds)) as MemoryWriteResult.Committed).atom

        assertTrue(repository.forget(owner(), atom.atomId, atom.revision, "forget-call-1"))
        assertTrue(repository.forget(owner(), atom.atomId, atom.revision, "forget-call-1"))
        assertEquals(2, repository.atom(owner(), atom.atomId)?.revision)
    }

    private fun owner() = MemoryOwnerKey.Assistant

    private fun request(
        sourceIds: List<String>,
        objectText: String = "上海",
        confidence: Double = 0.9,
        singleValue: Boolean = false,
        factKey: String? = null,
        operation: MemoryOperation = MemoryOperation.ADD,
        targetAtomId: String? = null,
        expectedRevision: Int? = null,
        operationKey: String = "",
    ) = MemoryWriteRequest(
        owner = owner(),
        subject = "user",
        predicate = "lives_in",
        objectText = objectText,
        representation = "用户住在$objectText",
        confidence = confidence,
        singleValue = singleValue,
        factKey = factKey,
        operation = operation,
        targetAtomId = targetAtomId,
        expectedRevision = expectedRevision,
        operationKey = operationKey,
        sourceIds = sourceIds,
    )

    private suspend fun seedSources(vararg messageIds: String): List<String> {
        database.conversationDao().insertConversationRow(
            ConversationEntity(
                id = "c1",
                title = "t",
                thinkingEnabled = false,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        messageIds.forEachIndexed { index, id ->
            database.conversationDao().insertMessages(
                listOf(
                    ConversationMessageEntity(
                        id = id,
                        conversationId = "c1",
                        sortIndex = index,
                        type = "user",
                        content = "用户住在上海$id",
                    ),
                ),
            )
        }
        sourceRepository.captureConversation("c1")
        return sourceRepository.sourceIds(owner(), messageIds.toList())
    }
}
