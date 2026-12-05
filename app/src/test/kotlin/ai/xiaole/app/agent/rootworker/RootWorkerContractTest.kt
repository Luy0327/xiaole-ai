package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RootWorkerContractTest {
    @Test
    fun acceptsOnlyCurrentVersionBoundedRequestsWithFutureDeadlines() {
        val valid = request()
        assertEquals(RootWorkerValidation.Valid, RootWorkerContract.validate(valid, nowElapsedRealtimeMs = 100L))
        assertEquals(
            RootWorkerValidation.Invalid("WORKER_PROTOCOL_MISMATCH"),
            RootWorkerContract.validate(valid.copy(protocolVersion = 0), nowElapsedRealtimeMs = 100L),
        )
        assertEquals(
            RootWorkerValidation.Invalid("WORKER_DEADLINE_EXPIRED"),
            RootWorkerContract.validate(valid.copy(deadlineElapsedRealtimeMs = 100L), nowElapsedRealtimeMs = 100L),
        )
        assertEquals(
            RootWorkerValidation.Invalid("WORKER_TASK_ID_INVALID"),
            RootWorkerContract.validate(valid.copy(sourceTaskId = "../bad"), nowElapsedRealtimeMs = 100L),
        )
    }

    @Test
    fun requestBoundsDependOnOperationAndRejectUnknownPayloads() {
        val tooLarge = ByteArray(RootWorkerContract.MAX_REQUEST_BYTES + 1)
        val validation = RootWorkerContract.validate(request(payload = tooLarge), nowElapsedRealtimeMs = 100L)
        assertEquals(RootWorkerValidation.Invalid("WORKER_INPUT_LIMIT"), validation)
        assertTrue(RootWorkerContract.MAX_REQUEST_BYTES <= 128 * 1024)
    }

    @Test
    fun terminalInputHasASmallerLimitThanFixedCommands() {
        val terminalInput = request(
            operation = RootWorkerOperation.TERMINAL_SESSION_INPUT,
            payload = ByteArray(32 * 1024 + 1),
        )
        assertEquals(
            RootWorkerValidation.Invalid("WORKER_INPUT_LIMIT"),
            RootWorkerContract.validate(terminalInput, nowElapsedRealtimeMs = 100L),
        )
        assertEquals(
            RootWorkerValidation.Valid,
            RootWorkerContract.validate(
                terminalInput.copy(operation = RootWorkerOperation.FIXED_COMMAND),
                nowElapsedRealtimeMs = 100L,
            ),
        )
    }

    @Test
    fun resultEnforcesCombinedOutputLimit() {
        try {
            RootWorkerResult(
                ownerUid = 10_123,
                androidUserId = 0,
                sourceType = "test",
                sourceTaskId = "task-1",
                workerInstanceId = "worker-1",
                workerTaskId = "worker-task-1",
                generation = 1,
                state = RootWorkerTaskState.SUCCEEDED,
                stdout = ByteArray(160 * 1024),
                stderr = ByteArray(160 * 1024),
            )
            fail("Expected combined output over the protocol limit to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: stdout and stderr share one transaction size budget.
        }
    }

    private fun request(
        taskId: String = "task-1",
        protocolVersion: Int = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        deadlineElapsedRealtimeMs: Long = 5_000L,
        payload: ByteArray = "id -u".toByteArray(),
        operation: RootWorkerOperation = RootWorkerOperation.FIXED_COMMAND,
    ) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = protocolVersion,
        appVersion = "4.0.0",
        ownerUid = 10_123,
        androidUserId = 0,
        sourceType = "test",
        sourceTaskId = taskId,
        operation = operation,
        deadlineElapsedRealtimeMs = deadlineElapsedRealtimeMs,
        payload = payload,
    )
}
