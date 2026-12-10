package ai.xiaole.app.ui.components

import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusIndicatorTest {
    @Test
    fun scheduledStatusesMapToTheSharedRunStatusMatrix() {
        assertEquals(RunStatusKey.RUNNING, ScheduledTaskRunStatus.RUNNING.toRunStatusKey())
        assertEquals(RunStatusKey.AWAITING_DECISION, ScheduledTaskRunStatus.WAITING_FOR_DECISION.toRunStatusKey())
        assertEquals(RunStatusKey.UNKNOWN_RESULT, ScheduledTaskRunStatus.UNKNOWN_RESULT.toRunStatusKey())
        assertEquals(RunStatusKey.SUCCEEDED, ScheduledTaskRunStatus.DELIVERED.toRunStatusKey())
        assertEquals(RunStatusKey.SUCCEEDED, ScheduledTaskRunStatus.NO_CHANGE.toRunStatusKey())
        assertEquals(RunStatusKey.FAILED, ScheduledTaskRunStatus.FAILED.toRunStatusKey())
        assertEquals(RunStatusKey.FAILED, ScheduledTaskRunStatus.TIMEOUT.toRunStatusKey())
        assertEquals(RunStatusKey.INTERRUPTED, ScheduledTaskRunStatus.INTERRUPTED.toRunStatusKey())
        assertEquals(RunStatusKey.CANCELLED, ScheduledTaskRunStatus.CANCELLED.toRunStatusKey())
        assertEquals(RunStatusKey.SKIPPED, ScheduledTaskRunStatus.SKIPPED.toRunStatusKey())
        assertEquals(RunStatusKey.QUEUED, null.toRunStatusKey())
    }
}
