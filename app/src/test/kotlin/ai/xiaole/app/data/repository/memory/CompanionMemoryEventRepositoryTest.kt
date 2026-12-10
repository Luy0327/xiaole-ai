package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.assertions.MemorySourceBatchExtractor
import ai.xiaole.app.agent.memory.core.MemoryEvidence
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryRecallService
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.companion.CompanionLifeEventEntity
import ai.xiaole.app.data.db.XiaoleDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionMemoryEventRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var memory: MemoryRepository
    private lateinit var repository: CompanionMemoryEventRepository
    private lateinit var recall: MemoryRecallService

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        memory = MemoryRepository(database, sources)
        repository = CompanionMemoryEventRepository(memory, sources)
        recall = MemoryRecallService(memory, sources, clock = { 1_000_000_000L })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun recordsIdempotentExperienceWithEvidenceAndOwnerScopedRecall(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        insertConversation("c1", """{"characterId":"c1"}""")
        val eventId = "life-event-1"
        val content = "完成了整理书架"

        val first = repository.record(owner, eventId, "plan_completed", content, 10L, importance = 140)

        assertTrue(first is MemoryWriteResult.Committed)
        val atom = (first as MemoryWriteResult.Committed).atom
        assertEquals(owner, atom.owner)
        assertEquals("experience", atom.memoryKind)
        assertEquals("character", atom.subject)
        assertEquals("plan_completed", atom.predicate)
        assertEquals("plan_completed", atom.dimension)
        assertEquals(100, atom.importance)
        assertEquals(1.0, atom.confidence, 0.0)

        val evidence = memory.evidence(owner, atom.atomId, atom.revision)
        assertEquals(1, evidence.size)
        val source = sources.readSource(owner, evidence.single().sourceId)
        assertNotNull(source)
        assertEquals(MemorySourceRepository.sha256(eventId), source?.sourceKey)
        assertEquals("companion_event", source?.sourceType)
        assertEquals("companion_event", source?.speaker)
        assertEquals(content, source?.content)
        assertEquals(0, evidence.single().start)
        assertEquals(content.length, evidence.single().end)

        val replay = repository.record(owner, eventId, "plan_completed", content, 10L, importance = 140)
        assertTrue(replay is MemoryWriteResult.Replayed)
        assertEquals(atom.atomId, (replay as MemoryWriteResult.Replayed).atomId)
        assertEquals(1, memory.activeAtoms(owner).size)

        val ownerRecall = recall.recall("c1", owner, "整理书架")
        val wrongOwnerRecall = recall.recall("c1", MemoryOwnerKey.Assistant, "整理书架")
        assertTrue((ownerRecall.core + ownerRecall.relevant).any { it.text.contains(content) })
        assertTrue((wrongOwnerRecall.core + wrongOwnerRecall.relevant).isEmpty())
    }

    @Test
    fun recentCompanionEventsAreChronologicalAndOwnerScoped(): Unit = runBlocking(Dispatchers.IO) {
        val firstOwner = MemoryOwnerKey.character("c1")
        val otherOwner = MemoryOwnerKey.character("c2")
        repository.record(firstOwner, "older", "plan_completed", "整理书架", 10L)
        repository.record(firstOwner, "newer", "together", "共同活动记录", 30L)
        repository.record(otherOwner, "other", "plan_completed", "其他角色事件", 40L)

        val events = sources.recentCompanionEvents(firstOwner, 10)

        assertEquals(listOf(30L, 10L), events.mapNotNull { it.occurredAt })
        assertTrue(events.none { it.content.contains("其他角色") })
    }

    @Test
    fun userCorrectionSourceCanCreateAnAuditableNewRevision(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val original = repository.record(owner, "original", "plan_completed", "用户偏好旧值", 10L)
        val atom = (original as MemoryWriteResult.Committed).atom
        val correctionText = "用户确认修正：用户偏好新值"
        val correctionSource = sources.captureCompanionEvent(
            owner = owner,
            eventId = "memory-correction:${atom.atomId}:${atom.revision}",
            eventType = "memory_correction",
            content = correctionText,
            occurredAt = 20L,
        )
        assertNotNull(correctionSource)

        val corrected = memory.write(
            MemoryWriteRequest(
                owner = owner,
                subject = atom.subject,
                predicate = atom.predicate,
                objectText = "用户偏好新值",
                representation = "用户偏好新值",
                confidence = 1.0,
                operation = ai.xiaole.app.agent.memory.core.MemoryOperation.CORRECT,
                targetAtomId = atom.atomId,
                expectedRevision = atom.revision,
                operationKey = "memory-correction:${atom.atomId}:${atom.revision}",
                sourceIds = listOf(requireNotNull(correctionSource)),
                memoryKind = atom.memoryKind,
                dimension = atom.dimension,
                evidence = listOf(MemoryEvidence(requireNotNull(correctionSource), 0, correctionText.length)),
            ),
        )

        assertTrue(corrected is MemoryWriteResult.Committed)
        val correctedAtom = (corrected as MemoryWriteResult.Committed).atom
        assertEquals(atom.atomId, correctedAtom.atomId)
        assertEquals(atom.revision + 1, correctedAtom.revision)
        assertEquals("用户偏好新值", correctedAtom.representation)
        assertEquals(correctionSource, memory.evidence(owner, correctedAtom.atomId, correctedAtom.revision).single().sourceId)
    }

    @Test
    fun forgettingOneDomainRemovesOnlyItsSourcesAndDerivedAtoms(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        repository.record(owner, "life", "plan_completed", "完成了计划", 10L)
        repository.record(owner, "watch", "together", "共同活动回顾", 20L)

        val removed = memory.forgetCompanionEvents(owner, setOf("together"))

        assertEquals(1, removed)
        assertEquals(listOf("完成了计划"), memory.activeAtoms(owner).map { it.representation })
    }

    @Test
    fun eventConsentCanDenyRecordingBeforeAnySourceIsWritten(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.character("c1")
        val deniedRepository = CompanionMemoryEventRepository(memory, sources) { _, _ -> false }

        val result = deniedRepository.record(owner, "not-consented", "diary", "一段日记内容", 10L)

        assertNull(result)
        assertTrue(database.memoryDao().sourcesByIdentity(
            owner.value,
            "companion_event",
            MemorySourceRepository.sha256("not-consented"),
        ).isEmpty())
    }

    @Test
    fun backfillRequiresConsentAndIndexesExistingLifeEventIdempotently(): Unit = runBlocking(Dispatchers.IO) {
        val context = RuntimeEnvironment.getApplication() as Context
        val owner = MemoryOwnerKey.character("backfill-${System.nanoTime()}")
        val event = CompanionLifeEventEntity(
            eventId = "existing-plan",
            ownerKey = owner.value,
            kind = "plan_completed",
            summary = "整理了书架",
            occurredAt = 10L,
        )
        database.companionGrowthDao().insertEvent(event)
        val policy = CompanionMemoryPolicyRepository(context)
        val backfill = CompanionMemoryEventBackfillRepository(context, database)

        val denied = backfill.backfill(owner, CompanionMemoryDomain.LIFE)
        assertEquals(0, denied.attempted)
        assertTrue(memory.activeAtoms(owner).isEmpty())

        policy.setEventEnabled(owner, CompanionMemoryDomain.LIFE, true)
        val first = backfill.backfill(owner, CompanionMemoryDomain.LIFE)
        val retry = backfill.backfill(owner, CompanionMemoryDomain.LIFE)

        assertEquals(1, first.indexed)
        assertEquals(1, retry.indexed)
        assertEquals(1, memory.activeAtoms(owner).size)
    }

    @Test
    fun expiredJournalProjectionIsDeletedWithoutDeletingAuthoritativeEntry(): Unit = runBlocking(Dispatchers.IO) {
        val context = RuntimeEnvironment.getApplication() as Context
        val owner = MemoryOwnerKey.character("retention-${System.nanoTime()}")
        val policy = CompanionMemoryPolicyRepository(context)
        policy.setEventEnabled(owner, CompanionMemoryDomain.JOURNAL, true)
        repository.record(owner, "old-diary", "diary", "今天写了一段日记", 10L)

        val removed = policy.maintain(
            owner = owner,
            sources = sources,
            memory = memory,
            now = 31L * 24 * 60 * 60 * 1000,
        )

        assertEquals(1, removed)
        assertTrue(memory.activeAtoms(owner).isEmpty())
        assertEquals(0, database.memoryDao().sourcesByIdentity(
            owner.value,
            "companion_event",
            MemorySourceRepository.sha256("old-diary"),
        ).size)
    }

    @Test
    fun rejectedOrOversizedEventsDoNotWriteSourcesOrAtoms(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val oversizedEventId = "e".repeat(497)
        val rejected = repository.record(owner, "secret-event", "journal", "验证码是 123456", 10L)
        val oversizedId = repository.record(
            owner = owner,
            eventId = oversizedEventId,
            eventType = "journal",
            content = "A normal event",
            occurredAt = 10L,
        )

        assertNull(rejected)
        assertNull(oversizedId)
        assertTrue(
            database.memoryDao().sourcesByIdentity(
                owner.value,
                "companion_event",
                MemorySourceRepository.sha256("secret-event"),
            ).isEmpty(),
        )
        assertTrue(
            database.memoryDao().sourcesByIdentity(
                owner.value,
                "companion_event",
                MemorySourceRepository.sha256(oversizedEventId),
            ).isEmpty(),
        )
        assertTrue(memory.activeAtoms(owner).isEmpty())
    }

    @Test
    fun companionEventSourcesAreRejectedByExternalAssertionExtractor(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val sourceId = sources.captureCompanionEvent(owner, "event-1", "journal", "A short entry", 10L)
        val source = sources.readSource(owner, requireNotNull(sourceId))
        var rejected = false

        try {
            MemorySourceBatchExtractor(memory).extract(
                owner = owner,
                sources = listOf(requireNotNull(source)),
                autoAccept = false,
                stillAuthorized = { true },
                modelCall = { error("Companion events must not reach the external extractor") },
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
    }

    @Test
    fun indexerLogsMemoryWriteRejectionWithoutEventContent(): Unit = runBlocking(Dispatchers.IO) {
        val owner = MemoryOwnerKey.Assistant
        val eventId = "conflicting-event"
        val content = "Original event text"
        val sourceId = requireNotNull(sources.captureCompanionEvent(owner, eventId, "journal", content, 10L))
        val conflictingWrite = memory.write(
            MemoryWriteRequest(
                owner = owner,
                subject = "character",
                predicate = "journal",
                objectText = "Different event text",
                representation = "Different event text",
                confidence = 1.0,
                operationKey = "companion-event:$eventId",
                sourceIds = listOf(sourceId),
                memoryKind = "experience",
                dimension = "journal",
                evidence = listOf(MemoryEvidence(sourceId, 0, content.length)),
            ),
        )
        assertTrue(conflictingWrite is MemoryWriteResult.Committed)
        ShadowLog.clear()

        CompanionMemoryEventRepository.indexer(database)(owner, eventId, "journal", content, 10L, 30)

        val logs = ShadowLog.getLogs()
        assertTrue(logs.any { it.msg.contains("MEMORY_OPERATION_CONFLICT") })
        assertTrue(logs.none { it.msg.contains(content) })
    }

    private suspend fun insertConversation(id: String, roleplayJson: String) {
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
}
