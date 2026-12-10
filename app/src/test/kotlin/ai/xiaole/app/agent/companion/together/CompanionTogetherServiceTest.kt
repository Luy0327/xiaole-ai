package ai.xiaole.app.agent.companion.together

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionTogetherServiceTest {
    private val root = File(RuntimeEnvironment.getApplication().noBackupFilesDir, "together_service_test")

    private fun service(
        growthRecorder: suspend (MemoryOwnerKey, String, String, Int, Long) -> Unit = { _, _, _, _, _ -> },
        clock: () -> Long = { 1_000L },
        memoryEventRecorder: suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit =
            { _, _, _, _, _, _ -> },
    ): CompanionTogetherService {
        root.deleteRecursively()
        return CompanionTogetherService(
            store = CompanionTogetherSessionStore(root),
            growthRecorder = growthRecorder,
            clock = clock,
            idFactory = { "session-1" },
            memoryEventRecorder = memoryEventRecorder,
        )
    }

    private val scope = CompanionTogetherScope(MemoryOwnerKey.character("character-1"), "conversation-1")

    @Test
    fun beginStatusUpdateAndEndPersistOnlyAnEndEvent(): Unit = runBlocking {
        val growth = mutableListOf<String>()
        val service = service(growthRecorder = { _, id, summary, _, _ ->
            growth += "$id:$summary"
        })
        val begun = JSONObject(service.execute(scope, JSONObject()
            .put("action", "begin")
            .put("mode", "work")
            .put("goal", "Finish the review")))
        assertTrue(begun.getBoolean("ok"))
        assertEquals("active", begun.getString("state"))
        assertFalse(begun.getBoolean("external_action_performed"))
        assertTrue(growth.isEmpty())

        val sessionId = begun.getString("session_id")
        val status = JSONObject(service.execute(scope, JSONObject().put("action", "status")))
        assertEquals(sessionId, status.getString("session_id"))
        assertTrue(growth.isEmpty())

        val updated = JSONObject(service.execute(scope, JSONObject()
            .put("action", "update")
            .put("session_id", sessionId)
            .put("current_step", "Review tests")
            .put("progress", "One issue identified")))
        assertEquals("Review tests", updated.getString("current_step"))
        assertTrue(growth.isEmpty())

        val ended = JSONObject(service.execute(scope, JSONObject()
            .put("action", "end")
            .put("session_id", sessionId)))
        assertEquals("ended", ended.getString("state"))
        assertFalse(ended.getBoolean("active"))
        assertEquals(1, growth.size)
        assertTrue(growth.single().contains("Finish the review"))
        assertTrue(growth.single().contains("Review tests"))

        val secondEnd = JSONObject(service.execute(scope, JSONObject()
            .put("action", "end")
            .put("session_id", sessionId)))
        assertTrue(secondEnd.getBoolean("ok"))
        assertEquals(1, growth.size)
    }

    @Test
    fun beginDoesNotClaimCallOrPlaybackAndIsIdempotent(): Unit = runBlocking {
        val service = service()
        val first = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "voice")))
        val second = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "watch")))

        assertEquals("voice", second.getString("mode"))
        assertEquals(first.getString("session_id"), second.getString("session_id"))
        assertTrue(second.getBoolean("reused"))
        assertFalse(second.getBoolean("external_action_performed"))
        assertTrue(second.getBoolean("record_only"))
    }

    @Test
    fun stateIsIsolatedByOwnerAndConversation(): Unit = runBlocking {
        val service = service()
        service.execute(scope, JSONObject().put("action", "begin").put("mode", "watch"))

        val otherConversation = JSONObject(service.execute(
            scope.copy(conversationId = "conversation-2"),
            JSONObject().put("action", "status"),
        ))
        val otherOwner = JSONObject(service.execute(
            scope.copy(owner = MemoryOwnerKey.character("character-2")),
            JSONObject().put("action", "status"),
        ))
        assertFalse(otherConversation.getBoolean("active"))
        assertFalse(otherOwner.getBoolean("active"))
        assertNull(otherConversation.optString("session_id").takeIf(String::isNotBlank))
    }

    @Test
    fun rejectsExternalEffectClaimsInvalidModesAndOutOfRangePosition(): Unit = runBlocking {
        val service = service()
        assertFalse(JSONObject(service.execute(scope, JSONObject()
            .put("action", "begin").put("mode", "camera_call"))).getBoolean("ok"))
        val begun = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "watch")))
        val invalid = JSONObject(service.execute(scope, JSONObject()
            .put("action", "update")
            .put("session_id", begun.getString("session_id"))
            .put("position_seconds", 604_801)))
        assertEquals("ARGUMENT_INVALID", invalid.getString("code"))
    }

    @Test
    fun failedGrowthWriteCanRetryEndWithoutDuplicateEventIdentity(): Unit = runBlocking {
        var shouldFail = true
        val eventIds = mutableListOf<String>()
        val service = service(growthRecorder = { _, id, _, _, _ ->
            eventIds += id
            if (shouldFail) error("simulated database failure")
        })
        val begun = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "watch")))
        val sessionId = begun.getString("session_id")
        val failed = JSONObject(service.execute(scope, JSONObject().put("action", "end").put("session_id", sessionId)))
        assertFalse(failed.getBoolean("ok"))
        assertEquals("OPERATION_FAILED", failed.getString("code"))
        assertEquals("ending", CompanionTogetherSessionStore(root).read(scope)?.state?.wire)

        shouldFail = false
        val ended = JSONObject(service.execute(scope, JSONObject().put("action", "end").put("session_id", sessionId)))
        assertEquals("ended", ended.getString("state"))
        assertEquals(2, eventIds.size)
        assertEquals(eventIds[0], eventIds[1])
    }

    @Test
    fun endIndexesOnlyAfterGrowthCommitAndIndexFailureDoesNotBlockEnding(): Unit = runBlocking {
        var growthCommitted = false
        val indexed = mutableListOf<List<Any>>()
        val service = service(
            growthRecorder = { _, _, _, _, _ -> growthCommitted = true },
            memoryEventRecorder = { owner, id, type, content, occurredAt, importance ->
                assertTrue(growthCommitted)
                indexed += listOf(owner, id, type, content, occurredAt, importance)
                error("memory index unavailable")
            },
        )
        val begun = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "work")))

        val ended = JSONObject(service.execute(scope, JSONObject()
            .put("action", "end")
            .put("session_id", begun.getString("session_id"))))

        assertEquals("ended", ended.getString("state"))
        assertEquals(1, indexed.size)
        assertEquals(scope.owner, indexed.single()[0])
        assertEquals("together", indexed.single()[2])
        assertTrue(indexed.single()[3].toString().contains("共同活动记录"))
    }

    @Test
    fun repeatedEndRetriesMemoryIndexWithStableEventIdentityAndTime(): Unit = runBlocking {
        var now = 1_000L
        val indexed = mutableListOf<Pair<String, Long>>()
        val service = service(
            clock = { now++ },
            memoryEventRecorder = { _, id, _, _, occurredAt, _ ->
                indexed += id to occurredAt
                if (indexed.size == 1) error("temporary index failure")
            },
        )
        val begun = JSONObject(service.execute(scope, JSONObject().put("action", "begin").put("mode", "watch")))
        val endArgs = JSONObject().put("action", "end").put("session_id", begun.getString("session_id"))

        assertEquals("ended", JSONObject(service.execute(scope, endArgs)).getString("state"))
        service.execute(scope, endArgs)

        assertEquals(2, indexed.size)
        assertEquals(indexed[0], indexed[1])
    }
}
