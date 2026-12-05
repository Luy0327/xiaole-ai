package ai.xiaole.app.ui.state

import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskTriggerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R23/P30：结果未知必须人工核对；未确认前禁止重跑。 */
class UnknownResultResolutionTest {

    private fun unknownRun() = ScheduledTaskRun(
        id = "run-1",
        taskId = "task-1",
        triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
        scheduledForAt = 100L,
        startedAt = 100L,
        status = ScheduledTaskRunStatus.UNKNOWN_RESULT,
        summary = "发送消息后在途结果未知",
        pendingDecisionId = "dec-1",
    )

    @Test
    fun unknown_blocksRerun_andStillUnknownKeepsSuspension() {
        assertTrue(UnknownResultResolution.blocksRerun(unknownRun()))
        val stillUnknown = UnknownResultResolution.resolve(
            run = unknownRun(),
            action = UnknownResultAction.STILL_UNKNOWN,
            nowMs = 500L,
        )
        assertEquals(ScheduledTaskRunStatus.UNKNOWN_RESULT, stillUnknown.status)
        assertEquals("dec-1", stillUnknown.pendingDecisionId)
        assertTrue(UnknownResultResolution.blocksRerun(stillUnknown))
    }

    @Test
    fun confirmNotExecuted_becomesInterrupted_andUnlocksRerun() {
        val resolved = UnknownResultResolution.resolve(
            run = unknownRun(),
            action = UnknownResultAction.CONFIRM_NOT_EXECUTED,
            nowMs = 500L,
        )

        assertEquals(ScheduledTaskRunStatus.INTERRUPTED, resolved.status)
        assertEquals(500L, resolved.finishedAt)
        assertNull(resolved.pendingDecisionId)
        assertTrue(resolved.summary.contains("人工确认未执行"))
        assertFalse(UnknownResultResolution.blocksRerun(resolved))
    }

    @Test
    fun confirmExecuted_becomesCompleted_butKeepsManualProvenance() {
        val resolved = UnknownResultResolution.resolve(
            run = unknownRun(),
            action = UnknownResultAction.CONFIRM_EXECUTED,
            nowMs = 500L,
        )

        assertEquals(ScheduledTaskRunStatus.DELIVERED, resolved.status)
        assertEquals(500L, resolved.finishedAt)
        assertNull(resolved.pendingDecisionId)
        assertTrue(resolved.summary.contains("人工确认已执行"))
        assertFalse(UnknownResultResolution.blocksRerun(resolved))
    }

    @Test
    fun nonUnknownRun_cannotBeRewrittenByReconciliation() {
        val completed = unknownRun().copy(status = ScheduledTaskRunStatus.DELIVERED, pendingDecisionId = null)

        val resolved = UnknownResultResolution.resolve(
            run = completed,
            action = UnknownResultAction.CONFIRM_NOT_EXECUTED,
            nowMs = 500L,
        )

        assertEquals(completed, resolved)
    }
}
