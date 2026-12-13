package ai.xiaole.app.data.repository.memory

import android.content.Context
import androidx.room.Room
import ai.xiaole.app.agent.memory.core.MemoryEvidence
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryWriteRequest
import ai.xiaole.app.agent.memory.core.MemoryWriteResult
import ai.xiaole.app.data.db.ConversationEntity
import ai.xiaole.app.data.db.ConversationMessageEntity
import ai.xiaole.app.data.db.XiaoleDatabase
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
class MemoryReflectCandidateRepositoryTest {
    private lateinit var database: XiaoleDatabase
    private lateinit var sources: MemorySourceRepository
    private lateinit var memory: MemoryRepository
    private lateinit var candidates: MemoryReflectCandidateRepository
    private val owner = MemoryOwnerKey.Assistant

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = MemorySourceRepository(database)
        memory = MemoryRepository(database, sources)
        candidates = MemoryReflectCandidateRepository(database, memory, sources, CompanionMemoryPolicyRepository(context))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun remoteConsentOffExcludesEventsAndEventBackedFactsButAllowsDirectUserFacts(): Unit = runBlocking(Dispatchers.IO) {
        val userSource = captureUserMessage("I enjoy quiet walks")
        val direct = writeFact("I enjoy quiet walks", userSource)
        writeFact("The user celebrates birthdays in June", userSource)
        val eventSource = requireNotNull(
            sources.captureCompanionEvent(owner, "reflect-event", "together", "We walked together beside the river.", 10L),
        )
        val eventFact = writeFact("A walk by the river happened", eventSource)
        val snapshot = candidates.candidates(owner, "walk quiet", remoteEventsConsented = false, providerLocal = false)

        assertFalse(snapshot.remoteEventsConsented)
        assertTrue(snapshot.events.isEmpty())
        assertEquals(setOf(direct.atomId), snapshot.facts.map { it.ref.atomId }.toSet())
        assertFalse(snapshot.facts.any { it.ref.atomId == eventFact.atomId })
    }

    @Test
    fun localProviderGetsOnlyEnabledUnexpiredEventsForOwner(): Unit = runBlocking(Dispatchers.IO) {
        val policy = CompanionMemoryPolicyRepository(RuntimeEnvironment.getApplication())
        val firstOwner = MemoryOwnerKey.character("reflect-enabled")
        val otherOwner = MemoryOwnerKey.character("reflect-other")
        sources.captureCompanionEvent(firstOwner, "allowed", "together", "We visited a quiet museum.", 1_000_000_000L)
        sources.captureCompanionEvent(firstOwner, "expired", "journal", "An old diary entry.", 1L)
        sources.captureCompanionEvent(otherOwner, "other", "together", "Another owner's event.", 1_000_000_000L)
        policy.setEventEnabled(firstOwner, CompanionMemoryDomain.TOGETHER, true)
        val repository = MemoryReflectCandidateRepository(database, memory, sources, policy, clock = { 1_000_000_000L })

        val snapshot = repository.candidates(firstOwner, "museum", remoteEventsConsented = false, providerLocal = true)

        assertEquals(listOf(MemorySourceRepository.sha256("allowed")), snapshot.events.map { it.ref.sourceKey })
    }

    @Test
    fun revalidationRejectsReferencesThatWereNotInTheCandidateSnapshot(): Unit = runBlocking(Dispatchers.IO) {
        val userSource = captureUserMessage("I enjoy quiet walks")
        writeFact("I enjoy quiet walks", userSource)
        val unrelatedFact = writeFact("The user celebrates birthdays in June", userSource)
        val snapshot = candidates.candidates(owner, "walk", remoteEventsConsented = false, providerLocal = false)
        val forgedButReal = ReflectRef.Fact(unrelatedFact.atomId, unrelatedFact.revision)

        assertFalse(forgedButReal in candidates.revalidate(snapshot, setOf(forgedButReal)))
    }

    @Test
    fun revalidationRejectsEventAfterRemoteConsentIsRevoked(): Unit = runBlocking(Dispatchers.IO) {
        val context = RuntimeEnvironment.getApplication() as Context
        val policy = CompanionMemoryPolicyRepository(context)
        val eventOwner = MemoryOwnerKey.character("reflect-revoke")
        policy.setEventEnabled(eventOwner, CompanionMemoryDomain.TOGETHER, true)
        policy.setRemoteReflectEventsEnabled(eventOwner, true)
        val sourceId = requireNotNull(
            sources.captureCompanionEvent(eventOwner, "revoked-event", "together", "We walked by the river.", 1_000_000_000L),
        )
        val repository = MemoryReflectCandidateRepository(database, memory, sources, policy, clock = { 1_000_000_000L })
        val snapshot = repository.candidates(eventOwner, "river", remoteEventsConsented = true, providerLocal = false)
        val ref = requireNotNull(snapshot.events.singleOrNull()).ref

        policy.setRemoteReflectEventsEnabled(eventOwner, false)

        assertTrue(ref !in repository.revalidate(snapshot, setOf(ref)))
        assertEquals(sourceId, ref.sourceId)
    }

    @Test
    fun candidateExcludesUserFactWhenConversationOwnerBindingChanges(): Unit = runBlocking(Dispatchers.IO) {
        val sourceId = captureUserMessage("I enjoy quiet walks")
        val fact = writeFact("I enjoy quiet walks", sourceId)
        database.conversationDao().updateRoleplayJson("reflect-c", """{"characterId":"rebound"}""")

        val snapshot = candidates.candidates(owner, "walks", remoteEventsConsented = false, providerLocal = false)

        assertFalse(snapshot.facts.any { it.ref.atomId == fact.atomId })
    }

    @Test
    fun chineseQueryCanMatchARelevantSubphraseInsideCandidateText(): Unit = runBlocking(Dispatchers.IO) {
        val sourceId = captureUserMessage("我喜欢安静散步")
        val fact = writeFact("用户喜欢安静散步", sourceId)

        val snapshot = candidates.candidates(owner, "散步习惯", remoteEventsConsented = false, providerLocal = false)

        assertTrue(snapshot.facts.any { it.ref.atomId == fact.atomId })
    }

    private suspend fun captureUserMessage(text: String): String {
        database.conversationDao().insertConversationRow(
            ConversationEntity(id = "reflect-c", title = "", thinkingEnabled = false, roleplayJson = "{}", createdAt = 1L, updatedAt = 1L),
        )
        database.conversationDao().insertMessages(
            listOf(ConversationMessageEntity(id = "reflect-m", conversationId = "reflect-c", sortIndex = 0, type = "user", content = text)),
        )
        return requireNotNull(sources.captureMessage("reflect-c", "reflect-m"))
    }

    private suspend fun writeFact(text: String, sourceId: String) =
        (memory.write(
            MemoryWriteRequest(
                owner = owner,
                subject = "user",
                predicate = "preference",
                objectText = text,
                representation = text,
                confidence = 0.9,
                sourceIds = listOf(sourceId),
                evidence = listOf(MemoryEvidence(sourceId, 0, database.memoryDao().source(sourceId)!!.content.length)),
            ),
        ) as MemoryWriteResult.Committed).atom
}
