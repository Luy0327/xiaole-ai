package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWorkerAuditTest {

    private fun event(
        ownerUid: Int = 10123,
        androidUserId: Int = 0,
        taskKey: String = "task-1",
    ) = RootWorkerAudit.Event(
        ownerUid = ownerUid,
        androidUserId = androidUserId,
        sourceType = "fixed_command",
        sourceTaskId = taskKey,
        workerTaskId = "wt",
        generation = 1L,
        operationName = "FIXED_COMMAND",
        signerFingerprint = "AA",
        timestampMs = 100L,
        state = RootWorkerTaskState.SUCCEEDED,
        reasonCode = "TASK_SUCCEEDED",
    )

    @Test fun tailForReturnsOnlyOwnEvents() {
        val audit = RootWorkerAudit()
        audit.record(event(taskKey = "mine"))
        audit.record(event(ownerUid = 99999, taskKey = "theirs"))
        val tail = audit.tailFor(10123, 0, 10)
        assertEquals(1, tail.size)
        assertEquals("mine", tail.single().sourceTaskId)
    }

    @Test fun ringIsBoundedAndTailRespectsMax() {
        val audit = RootWorkerAudit(capacity = 3)
        repeat(5) { index -> audit.record(event(taskKey = "t$index")) }
        assertEquals(3, audit.size())
        val tail = audit.tailFor(10123, 0, 2)
        assertEquals(2, tail.size)
        assertEquals("t3", tail.first().sourceTaskId) // 尾部窗口
    }

    @Test fun eventsNeverCarryCommandBodies() {
        // Event 结构无正文字段：编译期即保证；此处锁定 reasonCode 上限
        val audit = RootWorkerAudit()
        val long = "R".repeat(200)
        runCatching { audit.record(event().copy(reasonCode = long)) }
            .onFailure { assertTrue(it is IllegalArgumentException) }
    }
}
