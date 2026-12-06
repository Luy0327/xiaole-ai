package ai.xiaole.app.data.repository

import android.content.Context
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskDeliveryMode
import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskSchedule
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.data.model.ScheduledTaskTriggerKind
import ai.xiaole.app.data.model.ScheduledTaskTriggerSource
import ai.xiaole.app.ui.state.UnknownResultAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** P30 人工核对落库：只改写 UNKNOWN_RESULT，且排期不二次推进。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduledTaskUnknownResultRepositoryTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        XiaoleDatabase.closeForTests()
        context = RuntimeEnvironment.getApplication()
        ScheduledTaskRepository.init(context)
    }

    @After
    fun tearDown() = XiaoleDatabase.closeForTests()

    @Test
    fun confirmNotExecuted_persistsInterruptedAndClearsDecisionReference() = runBlocking {
        ScheduledTaskRepository.saveTask(
            task = ScheduledTask(
                id = "task-u",
                name = "task-u",
                prompt = "p",
                schedule = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = 60),
                deliveryMode = ScheduledTaskDeliveryMode.ALWAYS,
                sessionMode = ScheduledTaskSessionMode.ISOLATED,
            ),
            nowMs = 100L,
            context = context,
        )
        val run = ScheduledTaskRun(
            id = "run-u",
            taskId = "task-u",
            triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
            scheduledForAt = 100L,
            startedAt = 100L,
            status = ScheduledTaskRunStatus.UNKNOWN_RESULT,
            pendingDecisionId = "dec-u",
        )
        ScheduledTaskRepository.recordRunFinished(run, advanceSchedule = false, nowMs = 200L, context = context)

        val resolved = ScheduledTaskRepository.resolveUnknownResult(
            runId = run.id,
            action = UnknownResultAction.CONFIRM_NOT_EXECUTED,
            nowMs = 300L,
            context = context,
        )

        assertEquals(ScheduledTaskRunStatus.INTERRUPTED, resolved!!.status)
        assertEquals(null, resolved.pendingDecisionId)
        assertEquals(resolved, ScheduledTaskRepository.getRun(run.id, context))
    }
}
