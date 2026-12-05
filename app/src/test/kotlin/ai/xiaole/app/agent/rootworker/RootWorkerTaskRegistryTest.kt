package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWorkerTaskRegistryTest {
    @Test
    fun duplicateTaskIsIdempotentAndMismatchedReuseIsRejected() {
        val registry = RootWorkerTaskRegistry()
        val request = request("task-1", "read only")

        val first = registry.accept(request)
        val duplicate = registry.accept(request.copy(payload = request.payload.copyOf()))
        val conflicting = registry.accept(request("task-1", "write data"))

        assertEquals(first.workerTaskId, duplicate.workerTaskId)
        assertEquals(first.workerInstanceId, duplicate.workerInstanceId)
        assertEquals(first.generation, duplicate.generation)
        assertEquals(RootWorkerTaskState.ACCEPTED, duplicate.state)
        assertEquals(RootWorkerTaskState.FAILED, conflicting.state)
        assertEquals("TASK_ID_CONFLICT", conflicting.reasonCode)

        val operationConflict = registry.accept(
            request("task-1", "read only").copy(operation = RootWorkerOperation.TERMINAL_SESSION_CANCEL),
        )
        assertEquals("TASK_ID_CONFLICT", operationConflict.reasonCode)
    }

    @Test
    fun restartInterruptsOnlyUnfinishedTasksAndNeverReplaysThem() {
        val registry = RootWorkerTaskRegistry()
        val active = registry.accept(request("active", "write"))
        val completed = registry.accept(request("done", "read"))
        registry.markRunning(active.ownerUid, active.androidUserId, active.sourceType, active.sourceTaskId, active.workerTaskId, active.generation)
        registry.markRunning(completed.ownerUid, completed.androidUserId, completed.sourceType, completed.sourceTaskId, completed.workerTaskId, completed.generation)
        registry.complete(
            completed.ownerUid,
            completed.androidUserId,
            completed.sourceType,
            completed.sourceTaskId,
            completed.workerTaskId,
            completed.generation,
            exitCode = 0,
        )

        registry.onWorkerRestart()

        assertEquals(RootWorkerTaskState.INTERRUPTED, registry.query(active.ownerUid, active.androidUserId, "test", "active")?.state)
        assertEquals(RootWorkerTaskState.SUCCEEDED, registry.query(completed.ownerUid, completed.androidUserId, "test", "done")?.state)
        assertNotEquals(active.workerTaskId, registry.accept(request("new", "write")).workerTaskId)
        assertTrue(registry.query(active.ownerUid, active.androidUserId, "test", "active")!!.reasonCode.isNotBlank())
    }

    @Test
    fun cancellationIsIdempotentAndLateCompletionCannotOverrideCancelledState() {
        val registry = RootWorkerTaskRegistry()
        val accepted = registry.accept(request("task-cancel", "write"))
        registry.markRunning(accepted.ownerUid, accepted.androidUserId, accepted.sourceType, accepted.sourceTaskId, accepted.workerTaskId, accepted.generation)

        assertEquals(RootWorkerTaskState.CANCEL_REQUESTED, registry.cancel(accepted.ownerUid, accepted.androidUserId, accepted.sourceType, accepted.sourceTaskId)?.state)
        assertEquals(RootWorkerTaskState.CANCEL_REQUESTED, registry.cancel(accepted.ownerUid, accepted.androidUserId, accepted.sourceType, accepted.sourceTaskId)?.state)
        assertEquals(
            RootWorkerTaskState.CANCELLED,
            registry.complete(
                accepted.ownerUid,
                accepted.androidUserId,
                accepted.sourceType,
                accepted.sourceTaskId,
                accepted.workerTaskId,
                accepted.generation,
                exitCode = 0,
            )?.state,
        )
        assertEquals(RootWorkerTaskState.CANCELLED, registry.query(accepted.ownerUid, accepted.androidUserId, accepted.sourceType, accepted.sourceTaskId)?.state)
        assertEquals(
            null,
            registry.complete(
                accepted.ownerUid,
                accepted.androidUserId,
                accepted.sourceType,
                accepted.sourceTaskId,
                accepted.workerTaskId,
                accepted.generation,
                exitCode = 1,
            ),
        )
    }

    @Test
    fun staleGenerationCannotChangeCurrentTaskState() {
        val registry = RootWorkerTaskRegistry()
        val task = registry.accept(request("generation", "read"))

        assertEquals(
            null,
            registry.markRunning(task.ownerUid, task.androidUserId, task.sourceType, task.sourceTaskId, task.workerTaskId, task.generation + 1),
        )
        assertEquals(RootWorkerTaskState.ACCEPTED, registry.query(task.ownerUid, task.androidUserId, task.sourceType, task.sourceTaskId)?.state)
    }

    @Test
    fun sameLocalIdFromDifferentSourcesOwnsSeparateTasks() {
        val registry = RootWorkerTaskRegistry()
        val runtime = registry.accept(request("shared", "one"))
        val terminal = registry.accept(request("shared", "one").copy(sourceType = "terminal"))

        assertNotEquals(runtime.workerTaskId, terminal.workerTaskId)
        assertEquals(runtime.workerInstanceId, terminal.workerInstanceId)
        assertEquals(runtime.workerTaskId, registry.query(runtime.ownerUid, runtime.androidUserId, "test", "shared")?.workerTaskId)
        assertEquals(terminal.workerTaskId, registry.query(terminal.ownerUid, terminal.androidUserId, "terminal", "shared")?.workerTaskId)
    }

    @Test
    fun sameTaskIdentityInAnotherAndroidUserIsIsolated() {
        val registry = RootWorkerTaskRegistry()
        val owner = registry.accept(request("task", "payload"))
        val otherUser = registry.accept(request("task", "payload").copy(androidUserId = 10, ownerUid = 1_010_123))

        assertNotEquals(owner.workerTaskId, otherUser.workerTaskId)
        assertEquals(null, registry.query(owner.ownerUid, 10, "test", "task"))
        assertEquals(otherUser.workerTaskId, registry.query(otherUser.ownerUid, otherUser.androidUserId, "test", "task")?.workerTaskId)
    }

    private fun request(taskId: String, payload: String) = RootWorkerRequest(
        magic = RootWorkerContract.MAGIC,
        protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
        appVersion = "4.0.0",
        ownerUid = 10_123,
        androidUserId = 0,
        sourceType = "test",
        sourceTaskId = taskId,
        operation = RootWorkerOperation.FIXED_COMMAND,
        deadlineElapsedRealtimeMs = 10_000L,
        payload = payload.toByteArray(),
    )
}
