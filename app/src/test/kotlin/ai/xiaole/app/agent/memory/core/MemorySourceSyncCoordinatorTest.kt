package ai.xiaole.app.agent.memory.core

import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemorySourceType
import ai.xiaole.app.data.repository.memory.MemorySourceRepository
import ai.xiaole.app.data.repository.memory.MemoryRepository
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class MemorySourceSyncCoordinatorTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var database: XiaoleDatabase
    private val type = MemorySourceType.XIAOBU_MEMORY
    private var now = 1_000L
    private var rootGranted = true
    private var foreground = true

    @Before fun setup() {
        database = Room.inMemoryDatabaseBuilder(context, XiaoleDatabase::class.java).build()
    }

    @After fun close() = database.close()

    @Test fun gatesReadsAndResumesFromLastCommittedPage(): Unit = runBlocking(Dispatchers.IO) {
        val cursors = mutableListOf<String?>()
        var failSecond = true
        val coordinator = coordinator { cursor ->
            cursors += cursor
            when {
                cursor == null -> page("a", "a")
                failSecond -> JSONObject().put("ok", false).put("code", "FIXTURE_UNAVAILABLE")
                else -> page("b")
            }
        }
        coordinator.sync(manual = true)
        assertTrue(cursors.isEmpty())
        coordinator.configure(type, enabled = true)
        rootGranted = false
        coordinator.sync(manual = true)
        assertEquals("ROOT_REQUIRED", state().errorCode)
        assertTrue(cursors.isEmpty())
        rootGranted = true
        foreground = false
        coordinator.sync(manual = true)
        assertTrue(cursors.isEmpty())
        foreground = true
        coordinator.sync(manual = false)
        assertEquals(listOf(null, "a"), cursors)
        assertEquals("a", state().cursorJson)
        assertEquals("FIXTURE_UNAVAILABLE", state().errorCode)
        coordinator.sync(manual = false)
        assertEquals(2, cursors.size)
        failSecond = false
        coordinator.sync(manual = true)
        assertEquals(listOf(null, "a", "a"), cursors)
        assertNull(state().cursorJson)
        assertEquals(2, sources().size)
        now += 30 * 60 * 1_000
        coordinator.sync(manual = false)
        assertEquals(2, sources().size)
        assertTrue(sources().all { it.occurredAt == null })
    }

    @Test fun revokedConsentDiscardsPageBeforeItCanBeStored(): Unit = runBlocking(Dispatchers.IO) {
        lateinit var coordinator: MemorySourceSyncCoordinator
        coordinator = coordinator {
            runBlocking { coordinator.configure(type, enabled = false) }
            page("a", "a")
        }
        coordinator.configure(type, enabled = true)
        coordinator.sync(manual = true)
        assertFalse(state().enabled)
        assertNull(state().cursorJson)
        assertTrue(sources().isEmpty())
    }

    @Test fun confirmedFactsCanBeForgottenWithoutReimportOnTheNextScan(): Unit = runBlocking(Dispatchers.IO) {
        val coordinator = MemorySourceSyncCoordinator(
            context, { database }, { foreground }, { rootGranted }, { true }, { true }, { now },
            prepareReader = {},
            fetchPage = { _, _ -> page("a") },
            modelCall = { prompt ->
                val id = JSONArray(prompt.substringAfter("来源 JSON：\n")).getJSONObject(0).getString("id")
                """{"summary":"偏好","assertions":[{"subject":"user","dimension":"preference","value":"喜欢科幻小说","confidence":0.99,"evidence_source_ids":["$id"]}],"quotes":{"$id":"喜欢科幻小说"}}"""
            },
        )
        val owner = MemoryOwnerKey.Assistant
        val memory = MemoryRepository(database, MemorySourceRepository(database))
        coordinator.configure(type, enabled = true)
        coordinator.sync(manual = true)
        assertTrue(memory.activeAtoms(owner).isEmpty())
        val proposal = memory.pendingProposals(owner).single()
        val committed = memory.acceptProposal(owner, proposal.proposalId) as MemoryWriteResult.Committed
        val source = sources().single()
        assertEquals(source.sourceId, memory.evidence(owner, committed.atom.atomId, 1).single().sourceId)
        assertEquals(1, memory.forgetAdapter(owner, setOf(type)))
        assertFalse(state().enabled)
        assertTrue(memory.activeAtoms(owner).isEmpty())
        coordinator.configure(type, enabled = true)
        coordinator.sync(manual = true)
        assertTrue(sources().isEmpty())
        assertTrue(memory.pendingProposals(owner).isEmpty())
    }

    @Test fun forgettingOneSourceKeepsFactsWithOtherEvidence(): Unit = runBlocking(Dispatchers.IO) {
        val coordinator = coordinator { page("a").put("records", JSONArray()
            .put(JSONObject().put("source_key", "a").put("content", "我喜欢科幻小说"))
            .put(JSONObject().put("source_key", "b").put("content", "科幻小说是我的兴趣"))) }
        coordinator.configure(type, enabled = true)
        coordinator.sync(manual = true)
        val owner = MemoryOwnerKey.Assistant
        val memory = MemoryRepository(database, MemorySourceRepository(database))
        val records = sources()
        val original = (memory.write(MemoryWriteRequest(
            owner = owner, subject = "user", predicate = "preference",
            objectText = "科幻小说", representation = "用户喜欢科幻小说", confidence = 1.0,
            sourceIds = records.map { it.sourceId },
        )) as MemoryWriteResult.Committed).atom

        assertEquals(1, memory.forgetExternalSource(owner, records.first().sourceId))
        val remaining = memory.activeAtoms(owner).single()
        assertEquals(original.atomId, remaining.atomId)
        assertEquals(2, remaining.revision)
        assertEquals(listOf(records.last().sourceId), memory.evidence(owner, original.atomId, 2).map { it.sourceId })
    }

    private fun coordinator(fetch: (String?) -> JSONObject) = MemorySourceSyncCoordinator(
        context, { database }, { foreground }, { rootGranted }, { true }, { true }, { now },
        prepareReader = {},
        fetchPage = { _, cursor -> fetch(cursor) },
        modelCall = { """{"summary":"无事实","assertions":[]}""" },
    )

    private suspend fun state() = checkNotNull(database.memoryDao().sourceSyncState("assistant", type.wire))
    private suspend fun sources() = database.memoryDao().recentExternalSources("assistant", type.wire, 20)

    private fun page(id: String, cursor: String? = null) = JSONObject().put("ok", true)
        .put("records", JSONArray().put(JSONObject().put("source_key", id).put("content", "我喜欢科幻小说")))
        .put("next_cursor", cursor ?: JSONObject.NULL)
}
