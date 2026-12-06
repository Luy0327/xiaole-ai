package ai.xiaole.app.data.repository

import android.content.Context
import ai.xiaole.app.agent.scheduler.ScheduledDecisionFlow
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskDeliveryMode
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskSchedule
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.data.model.ScheduledTaskTriggerKind
import ai.xiaole.app.data.model.ScheduledTaskTriggerSource
import ai.xiaole.app.data.model.ScheduledTaskUnattendedPolicy
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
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

/**
 * R30 调度侧组合行为（DB 级，proot 门完整执行；宿主受 Robolectric/SQLite 环境墙影响）：
 * 决策出现按策略分流并推进排期防重派；裁决同一 runId 续行/终止；丢失转结果未知不重派。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduledTaskRepositoryDecisionWiringTest {

    private lateinit var context: Context
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    @Before
    fun setUp() {
        XiaoleDatabase.closeForTests()
        context = RuntimeEnvironment.getApplication()
        ScheduledTaskRepository.init(context)
    }

    @After
    fun tearDown() {
        XiaoleDatabase.closeForTests()
    }

    private suspend fun saveTask(id: String, policy: ScheduledTaskUnattendedPolicy) {
        ScheduledTaskRepository.saveTask(
            task = ScheduledTask(
                id = id,
                name = "t-$id",
                prompt = "p",
                schedule = ScheduledTaskSchedule(kind = ScheduledTaskTriggerKind.INTERVAL, intervalMinutes = 60),
                deliveryMode = ScheduledTaskDeliveryMode.ALWAYS,
                sessionMode = ScheduledTaskSessionMode.ISOLATED,
                unattendedPolicy = policy,
            ),
            nowMs = 1_000L,
            defaultZone = zone,
        )
    }

    private suspend fun recordStarted(taskId: String, runId: String) {
        ScheduledTaskRepository.recordRunStarted(
            run = ai.xiaole.app.data.model.ScheduledTaskRun(
                id = runId,
                taskId = taskId,
                triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
                scheduledForAt = 1_000L,
                startedAt = 1_000L,
                status = ScheduledTaskRunStatus.RUNNING,
            ),
            context = context,
        )
    }

    @Test
    fun decisionRequested_waitPolicy_marksWaitingAndAdvancesSchedule() = runBlocking {
        saveTask("task-w", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        recordStarted("task-w", "run-w")
        val nextRunBefore = ScheduledTaskRepository.getTask("task-w", context)!!.nextRunAt

        val waiting = ScheduledTaskRepository.onDecisionRequested("run-w", "dec-1", nowMs = 2_000L, context = context)

        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, waiting!!.status)
        assertEquals("dec-1", waiting.pendingDecisionId)
        // 排期已推进：同一 occurrence 不再被闹钟/对账重派，后续 occurrence 独立
        val nextRunAfter = ScheduledTaskRepository.getTask("task-w", context)!!.nextRunAt
        assertTrue(nextRunAfter == null || nextRunAfter > (nextRunBefore ?: 0L))
    }

    @Test
    fun decisionRequested_skipPolicy_marksSkippedWithoutDecision() = runBlocking {
        saveTask("task-s", ScheduledTaskUnattendedPolicy.SKIP_OCCURRENCE)
        recordStarted("task-s", "run-s")

        val skipped = ScheduledTaskRepository.onDecisionRequested("run-s", "dec-2", nowMs = 2_000L, context = context)

        assertEquals(ScheduledTaskRunStatus.SKIPPED, skipped!!.status)
        assertNull(skipped.pendingDecisionId)
        assertTrue(skipped.summary.contains("本次已跳过"))
    }

    @Test
    fun resolution_continueSameRun_resumesAndClearsReference() = runBlocking {
        saveTask("task-r", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        recordStarted("task-r", "run-r")
        ScheduledTaskRepository.onDecisionRequested("run-r", "dec-3", nowMs = 2_000L, context = context)

        val resumed = ScheduledTaskRepository.applyDecisionResolution(
            runId = "run-r",
            action = ScheduledDecisionFlow.ResolvedDecisionAction.ContinueSameRun,
            nowMs = 3_000L,
            context = context,
        )

        assertEquals("run-r", resumed!!.id)
        assertEquals(ScheduledTaskRunStatus.RUNNING, resumed.status)
        assertNull(resumed.pendingDecisionId)
    }

    @Test
    fun resolution_endRun_cancelsAndIsIdempotent() = runBlocking {
        saveTask("task-e", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        recordStarted("task-e", "run-e")
        ScheduledTaskRepository.onDecisionRequested("run-e", "dec-4", nowMs = 2_000L, context = context)

        val ended = ScheduledTaskRepository.applyDecisionResolution(
            runId = "run-e",
            action = ScheduledDecisionFlow.ResolvedDecisionAction.EndRun,
            nowMs = 3_000L,
            context = context,
        )
        assertEquals(ScheduledTaskRunStatus.CANCELLED, ended!!.status)
        assertNull(ended.pendingDecisionId)

        // 重复裁决不改变已落定记录
        val again = ScheduledTaskRepository.applyDecisionResolution(
            runId = "run-e",
            action = ScheduledDecisionFlow.ResolvedDecisionAction.ContinueSameRun,
            nowMs = 4_000L,
            context = context,
        )
        assertEquals(ScheduledTaskRunStatus.CANCELLED, again!!.status)
    }

    @Test
    fun restartReconcile_turnsWaitingWithoutCheckpointIntoUnknownAndKeepsSchedule() = runBlocking {
        saveTask("task-r", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        recordStarted("task-r", "run-r")
        ScheduledTaskRepository.onDecisionRequested("run-r", "dec-r", nowMs = 2_000L, context = context)
        val nextRunAt = ScheduledTaskRepository.getTask("task-r", context)!!.nextRunAt

        ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
            nowMs = 3_000L,
            rescheduleAlarm = false,
            context = context,
        )

        val run = ScheduledTaskRepository.getRun("run-r", context)!!
        assertEquals(ScheduledTaskRunStatus.UNKNOWN_RESULT, run.status)
        assertEquals("dec-r", run.pendingDecisionId)
        assertEquals(nextRunAt, ScheduledTaskRepository.getTask("task-r", context)!!.nextRunAt)
        assertTrue(ScheduledDecisionFlow.blocksDuplicateDispatch(run.status))
    }

    @Test
    fun unknownResult_keepsReferenceAndBlocksDuplicateDispatch() = runBlocking {
        saveTask("task-u", ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND)
        recordStarted("task-u", "run-u")
        ScheduledTaskRepository.onDecisionRequested("run-u", "dec-5", nowMs = 2_000L, context = context)

        val unknown = ScheduledTaskRepository.markRunUnknownResult("run-u", nowMs = 3_000L, context = context)

        assertEquals(ScheduledTaskRunStatus.UNKNOWN_RESULT, unknown!!.status)
        assertEquals("dec-5", unknown.pendingDecisionId)
        assertTrue(ScheduledDecisionFlow.blocksDuplicateDispatch(unknown.status))
        assertFalse(unknown.status.countsAsFailure)
    }
}
