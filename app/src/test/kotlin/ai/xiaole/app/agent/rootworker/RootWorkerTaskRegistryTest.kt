package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWorkerTaskRegistryTest {

    private val key = RootWorkerTaskRegistry.Key(10123, 0, "fixed_command", "task-1")

    private fun request(
        payload: ByteArray = byteArrayOf(1, 2, 3),
        sourceTaskId: String = "task-1",
    ) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "1.0.0",
        ownerUid = 10123,
        androidUserId = 0,
        sourceType = "fixed_command",
        sourceTaskId = sourceTaskId,
        operation = RootWorkerOperation.FIXED_COMMAND,
        callTimeoutMs = 10_000L,
        taskDeadlineElapsedRealtimeMs = null,
        payload = payload,
    )

    private fun acceptResult(registry: RootWorkerTaskRegistry, request: RootWorkerRequest): RootWorkerResult =
        when (val admission = registry.accept(request)) {
            is RootWorkerTaskRegistry.Admission.Accepted -> admission.result
            is RootWorkerTaskRegistry.Admission.Duplicate -> admission.result
            is RootWorkerTaskRegistry.Admission.Conflict -> admission.envelope
            RootWorkerTaskRegistry.Admission.RejectedCapacity -> throw AssertionError("rejected")
        }

    @Test fun acceptAssignsWorkerIdsAndIdempotentDuplicateReturnsOriginal() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val first = acceptResult(registry, request())
        assertEquals(RootWorkerTaskState.ACCEPTED, first.state)
        val second = acceptResult(registry, request())
        assertEquals(first.workerTaskId, second.workerTaskId)
        assertEquals(first.generation, second.generation)
    }

    @Test fun conflictingPayloadGetsMinimalEnvelopeWithoutExecutionFields() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val first = acceptResult(registry, request())
        val conflict = when (
            val admission = registry.accept(request(payload = byteArrayOf(9, 9)))
        ) {
            is RootWorkerTaskRegistry.Admission.Conflict -> admission.envelope
            else -> throw AssertionError("expected conflict")
        }
        assertEquals(RootWorkerReasonCodes.TASK_ID_CONFLICT, conflict.reasonCode)
        assertEquals(0, conflict.inlineTailSize)
        assertEquals(-1, conflict.exitCode)
        assertFalse(conflict.workerTaskId == first.workerTaskId) // 不携带既有任务身份
    }

    @Test fun admissionCapacityRejectsWithStableCodeAndNonTerminalNeverEvicted() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1", capacity = 2)
        acceptResult(registry, request(sourceTaskId = "a"))
        acceptResult(registry, request(sourceTaskId = "b"))
        val rejected = registry.accept(request(sourceTaskId = "c"))
        assertEquals(RootWorkerTaskRegistry.Admission.RejectedCapacity, rejected)
        // 非终态永不淘汰：evictTerminal 不动它们
        assertEquals(0, registry.evictTerminal(maxRetained = 0))
    }

    @Test fun lifecycleEdgesAndCancelStickyWinOverLateCompletion() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        val running = registry.markRunning(key, accepted.workerTaskId, accepted.generation)
        assertTrue(running is RootWorkerTaskRegistry.UpdateOutcome.Updated)
        // 取消受理 → CANCEL_REQUESTED → 完成被吞为 CANCELLED（取消粘滞）
        val requested = registry.cancel(key)
        assertEquals(
            RootWorkerTaskState.CANCEL_REQUESTED,
            (requested as RootWorkerTaskRegistry.UpdateOutcome.Updated).result.state,
        )
        val completed = registry.complete(key, accepted.workerTaskId, accepted.generation, exitCode = 0)
        assertEquals(
            RootWorkerTaskState.CANCELLED,
            (completed as RootWorkerTaskRegistry.UpdateOutcome.Updated).result.state,
        )
        // 晚到的超时不再覆盖终态
        val late = registry.markTimedOut(key, accepted.workerTaskId, accepted.generation)
        assertEquals(RootWorkerTaskState.CANCELLED, (late as RootWorkerTaskRegistry.UpdateOutcome.Updated).result.state)
    }

    @Test fun timeoutAppliesToAcceptedAndRunning() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        val timedOut = registry.markTimedOut(key, accepted.workerTaskId, accepted.generation)
        assertEquals(
            RootWorkerTaskState.TIMED_OUT,
            (timedOut as RootWorkerTaskRegistry.UpdateOutcome.Updated).result.state,
        )
    }

    @Test fun staleGenerationAndNotFoundAreDistinctOutcomes() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        val stale = registry.markRunning(key, accepted.workerTaskId, accepted.generation + 1)
        assertEquals(RootWorkerTaskRegistry.UpdateOutcome.StaleGeneration, stale)
        val missing = registry.markRunning(
            RootWorkerTaskRegistry.Key(10123, 0, "fixed_command", "nope"),
            accepted.workerTaskId,
            accepted.generation,
        )
        assertEquals(RootWorkerTaskRegistry.UpdateOutcome.NotFound, missing)
    }

    @Test fun queryDistinguishesFoundTombstoneAndExplicitNotFound() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        assertTrue(registry.query(key) is RootWorkerQueryResult.Found)
        registry.markRunning(key, accepted.workerTaskId, accepted.generation)
        registry.complete(key, accepted.workerTaskId, accepted.generation, exitCode = 0)
        assertEquals(1, registry.evictTerminal(maxRetained = 0))
        assertTrue(registry.query(key) is RootWorkerQueryResult.Tombstone)
        val other = RootWorkerTaskRegistry.Key(10123, 0, "fixed_command", "never")
        assertEquals(RootWorkerQueryResult.NotFound, registry.query(other))
    }

    @Test fun expiredResultProducesResultExpiredTombstone() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        registry.markRunning(key, accepted.workerTaskId, accepted.generation)
        registry.complete(key, accepted.workerTaskId, accepted.generation, exitCode = 0)
        registry.expireResult(key, nowElapsedRealtimeMs = 100L)
        val tombstone = registry.query(key) as RootWorkerQueryResult.Tombstone
        assertEquals(RootWorkerReasonCodes.TASK_RESULT_EXPIRED, tombstone.reasonCode)
    }

    @Test fun cancelUnconfirmedRecordsNonTerminalReason() {
        val registry = RootWorkerTaskRegistry(workerInstanceId = "w1")
        val accepted = acceptResult(registry, request())
        registry.markRunning(key, accepted.workerTaskId, accepted.generation)
        val outcome = registry.markCancelUnconfirmed(key) as RootWorkerTaskRegistry.UpdateOutcome.Updated
        assertEquals(RootWorkerReasonCodes.TASK_CANCEL_UNCONFIRMED, outcome.result.reasonCode)
        assertFalse(RootWorkerTaskTransitions.isTerminal(outcome.result.state))
    }
}
