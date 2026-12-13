package ai.xiaole.app.agent.memory.reflect

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.memory.ReflectCandidateSnapshot
import ai.xiaole.app.data.repository.memory.ReflectEventCandidate
import ai.xiaole.app.data.repository.memory.ReflectFactCandidate
import ai.xiaole.app.data.repository.memory.ReflectRef
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryReflectServiceTest {
    private val fact = ReflectFactCandidate(ReflectRef.Fact("atom-1", 3), "用户喜欢安静散步", 100L)
    private val event = ReflectEventCandidate(
        ReflectRef.Event("source-1", "companion_event", "event-key", "hash-v1"),
        "我们一起在河边散步",
        "together",
        200L,
    )
    private val snapshot = ReflectCandidateSnapshot(
        owner = MemoryOwnerKey.Assistant,
        facts = listOf(fact),
        events = listOf(event),
        remoteEventsConsented = false,
        providerLocal = true,
        fingerprint = "fingerprint",
    )

    @Test
    fun completionRunsExactlyOnceAndOnlyValidatedClaimsAreReturned(): Unit = runBlocking {
        var calls = 0
        val service = MemoryReflectService(
            complete = {
                calls++
                """{"answer":"偏好安静散步","claims":[{"text":"喜欢安静散步","support_refs":["F:atom-1:3"],"confidence_label":"medium"},{"text":"传闻错误","support_refs":["F:unknown:9"],"confidence_label":"high"}]}"""
            },
            revalidate = { _, refs -> refs.filterNot { it is ReflectRef.Event }.toSet() },
        )

        val result = service.reflect(snapshot, "过去的散步习惯", "散步偏好", "turn-1")

        assertEquals(1, calls)
        assertEquals(ReflectStatus.SUCCESS, result.status)
        assertEquals(1, result.claims.size)
        assertEquals("用户喜欢安静散步", result.claims.single().supportingText)
        assertTrue(result.claims.single().refs.single() == fact.ref)
        assertFalse(result.answer.isBlank())
    }

    @Test
    fun malformedJsonAndUncitedClaimsNeverExposeRawCompletion() = runBlocking {
        val malformed = MemoryReflectService(complete = { "plain prose with an unsupported personal claim" }, revalidate = { _, refs -> refs })
            .reflect(snapshot, "对比", "", "turn-2")

        assertEquals(ReflectStatus.INSUFFICIENT_EVIDENCE, malformed.status)
        assertTrue(malformed.answer.isBlank())
        assertTrue(malformed.claims.isEmpty())
    }

    @Test
    fun revokedReferencesAreRemovedBeforeResultConstruction() = runBlocking {
        val service = MemoryReflectService(
            complete = {
                """{"answer":"一起散步","claims":[{"text":"一起散步","support_refs":["E:source-1:hash-v1"],"confidence_label":"medium"}]}"""
            },
            revalidate = { _, _ -> emptySet() },
        )

        val result = service.reflect(snapshot, "散步", "", "turn-3")

        assertEquals(ReflectStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertTrue(result.claims.isEmpty())
        assertTrue(result.answer.isBlank())
    }

    @Test
    fun answerCannotContainUncitedClaimsOutsideTheValidatedClaimList() = runBlocking {
        val service = MemoryReflectService(
            complete = {
                """{"answer":"用户喜欢安静散步。用户准备辞职。","claims":[{"text":"用户喜欢安静散步","support_refs":["F:atom-1:3"],"confidence_label":"medium"}]}"""
            },
            revalidate = { _, refs -> refs },
        )

        val result = service.reflect(snapshot, "散步", "", "turn-4")

        assertEquals(ReflectStatus.SUCCESS, result.status)
        assertEquals("用户喜欢安静散步", result.answer)
        assertFalse(result.answer.contains("准备辞职"))
    }
}
