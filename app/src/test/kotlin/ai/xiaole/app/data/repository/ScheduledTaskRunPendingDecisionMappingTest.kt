package ai.xiaole.app.data.repository

import ai.xiaole.app.data.model.ScheduledTaskRun
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.data.model.ScheduledTaskTriggerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R30：ScheduledTaskRun 持久化待决 Decision **引用**（pending_decision_id），
 * 不复制 Decision 正文/续行 cursor（它们在 Runtime checkpoint）。旧记录默认 null。
 */
class ScheduledTaskRunPendingDecisionMappingTest {

    private fun run(pendingDecisionId: String? = null) = ScheduledTaskRun(
        id = "sched-run-1",
        taskId = "task-1",
        triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
        scheduledForAt = 1000L,
        startedAt = 1000L,
        status = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
        pendingDecisionId = pendingDecisionId,
    )

    @Test
    fun roundTrip_preservesPendingDecisionId() {
        val entity = with(ScheduledTaskRepository) { run("dec-9").toEntity() }
        assertEquals("dec-9", entity.pendingDecisionId)
        val domain = with(ScheduledTaskRepository) { entity.toDomain() }
        assertEquals("dec-9", domain.pendingDecisionId)
        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, domain.status)
    }

    @Test
    fun oldEntityWithoutField_mapsToNull() {
        // 旧记录（迁移后 pending_decision_id 为 NULL）→ null，不猜测关联
        val entity = with(ScheduledTaskRepository) { run(null).toEntity() }
        assertNull(entity.pendingDecisionId)
        val domain = with(ScheduledTaskRepository) { entity.toDomain() }
        assertNull(domain.pendingDecisionId)
    }
}
