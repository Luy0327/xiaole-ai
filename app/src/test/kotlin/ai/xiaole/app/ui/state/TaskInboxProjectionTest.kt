package ai.xiaole.app.ui.state

import ai.xiaole.app.data.model.ScheduledTask
import ai.xiaole.app.data.model.ScheduledTaskUnattendedPolicy
import ai.xiaole.app.data.model.ScheduledTaskSessionMode
import ai.xiaole.app.agent.scheduler.ScheduledTaskRunContext
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R30/P35：统一任务收件箱分组与顺序——需要处理不是终态历史。 */
class TaskInboxProjectionTest {
    @Test
    fun chatTaskDetailRoutesByStableTaskIdentityAndSystemByRunIdentity() {
        val chatTask = task("task-1", ScheduledTaskRunStatus.DELIVERED).copy(
            source = TaskInboxSource.CHAT,
            runId = "chat-run",
        )
        val systemTask = chatTask.copy(source = TaskInboxSource.SYSTEM, runId = "system-run")

        assertEquals(AppRoute.TaskDetail("chat", "task-1"), chatTask.toTaskDetailRoute())
        assertEquals(AppRoute.TaskDetail("system", "task-1", "system-run"), systemTask.toTaskDetailRoute())
    }

    @Test
    fun scheduledTaskDetailRouteKeepsTaskIdentityWithoutRunOverride() {
        val scheduledTask = task("schedule-1", ScheduledTaskRunStatus.DELIVERED).copy(
            source = TaskInboxSource.SCHEDULED,
            runId = "scheduled-run",
        )

        assertEquals(AppRoute.TaskDetail("scheduled_task", "schedule-1"), scheduledTask.toTaskDetailRoute())
    }

    @Test
    fun isolatedScheduledRunRoutesToItsReadOnlyRunDetail() {
        val isolatedRun = task("run-1", ScheduledTaskRunStatus.DELIVERED).copy(
            source = TaskInboxSource.SCHEDULED,
            runId = "run-1",
            isolatedScheduledRun = true,
        )

        assertEquals(AppRoute.TaskDetail("scheduled_task", "run-1", "run-1", readOnly = true), isolatedRun.toTaskDetailRoute())
    }

    @Test
    fun externalCompletedAndArchivedRunsShareConversationKeyForTaskDetail() {
        val result = TaskInboxTask.fromCompletedRun(
            ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.CompletedRun(
                handoff = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.EntryHandoff(
                    id = "handoff-system",
                    source = "test_system_source",
                    payload = ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload(
                        userText = "request",
                        conversationKey = "system-task",
                        title = "系统入口任务",
                    ).toJson(),
                ),
                result = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.RunResult(
                    runId = "system-run",
                    ok = true,
                    content = "done",
                ),
                createdAt = 200L,
            ),
        )
        val archive = TaskInboxTask.fromArchivedRun(
            ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore.ArchivedRun(
                handoff = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.EntryHandoff(
                    id = "handoff-system",
                    source = "test_system_source",
                    payload = ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload(
                        userText = "request",
                        conversationKey = "system-task",
                        title = "系统入口任务",
                    ).toJson(),
                ),
                events = emptyList(),
                result = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.RunResult(
                    runId = "system-run",
                    ok = true,
                    content = "done",
                ),
                createdAt = 200L,
            ),
        )

        assertEquals("system-task", result.id)
        assertEquals("system-task", archive.id)
        assertEquals(result.id, archive.id)
    }

    @Test
    fun chatTaskMergeGroupsRunsAndKeepsTheLatestResult() {
        val active = task("origin-message", ScheduledTaskRunStatus.RUNNING).copy(
            source = TaskInboxSource.CHAT,
            runId = "active-run",
        )
        val completed = active.copy(
            runId = "completed-run",
            lastStatus = ScheduledTaskRunStatus.DELIVERED,
            acknowledgeRuntimeResult = true,
        )

        val merged = mergeTaskInboxTasks(listOf(active, completed))

        assertEquals(1, merged.size)
        assertEquals("completed-run", merged.single().runId)
        assertTrue(merged.single().acknowledgeRuntimeResult)
    }


    private fun task(
        id: String,
        status: ScheduledTaskRunStatus?,
        updatedAt: Long = 100L,
        pendingDecisionId: String? = null,
        lastRunAt: Long = updatedAt,
    ) = TaskInboxTask(
        id = id,
        title = "task-$id",
        source = TaskInboxSource.SCHEDULED,
        lastStatus = status,
        updatedAt = updatedAt,
        lastRunAt = lastRunAt,
        summary = "summary-$id",
        pendingDecisionId = pendingDecisionId,
    )

    @Test
    fun needsAttention_keepsWaitingUnknownAndActionableFailureOutOfHistory() {
        val projection = TaskInboxProjection.build(
            listOf(
                task("waiting", ScheduledTaskRunStatus.WAITING_FOR_DECISION, pendingDecisionId = "d-1"),
                task("unknown", ScheduledTaskRunStatus.UNKNOWN_RESULT, pendingDecisionId = "d-2"),
                task("failed", ScheduledTaskRunStatus.FAILED),
                task("interrupted", ScheduledTaskRunStatus.INTERRUPTED),
                task("done", ScheduledTaskRunStatus.DELIVERED),
                task("skipped", ScheduledTaskRunStatus.SKIPPED),
            ),
        )

        assertEquals(
            setOf("waiting", "unknown", "failed", "interrupted"),
            projection.needsAttention.map { it.id }.toSet(),
        )
        assertEquals(listOf("done", "skipped"), projection.history.map { it.id })
    }

    @Test
    fun running_goesToInProgress_neverHistory() {
        val projection = TaskInboxProjection.build(
            listOf(task("running", ScheduledTaskRunStatus.RUNNING), task("done", ScheduledTaskRunStatus.NO_CHANGE)),
        )

        assertEquals(listOf("running"), projection.inProgress.map { it.id })
        assertEquals(listOf("done"), projection.history.map { it.id })
    }

    @Test
    fun decisionQueue_isStableByWaitingTime_thenId() {
        // 等待时长优先 = 最早产生/启动的在前；同时间按稳定 id，禁止集合迭代顺序。
        val projection = TaskInboxProjection.build(
            listOf(
                task("b", ScheduledTaskRunStatus.WAITING_FOR_DECISION, updatedAt = 300L, pendingDecisionId = "d-b"),
                task("a", ScheduledTaskRunStatus.WAITING_FOR_DECISION, updatedAt = 100L, pendingDecisionId = "d-a"),
                task("c", ScheduledTaskRunStatus.WAITING_FOR_DECISION, updatedAt = 100L, pendingDecisionId = "d-c"),
            ),
        )

        assertEquals(listOf("a", "c", "b"), projection.decisionQueue.map { it.id })
        assertEquals("d-a", projection.decisionQueue.first().pendingDecisionId)
    }

    @Test
    fun scheduledTask_mapsRealStateWithoutInventingRun() {
        val scheduled = ScheduledTask(
            id = "s-1",
            name = "日报",
            prompt = "写日报",
            unattendedPolicy = ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
            lastStatus = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
            lastRunAt = 900L,
            lastSummary = "等你决定是否发送",
            updatedAt = 950L,
        )

        val mapped = TaskInboxTask.fromScheduled(scheduled, pendingDecisionId = "dec-9")

        assertEquals("s-1", mapped.id)
        assertEquals("日报", mapped.title)
        assertEquals(TaskInboxSource.SCHEDULED, mapped.source)
        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, mapped.lastStatus)
        assertEquals("dec-9", mapped.pendingDecisionId)
        assertEquals(900L, mapped.lastRunAt)
    }

    @Test
    fun oldScheduledTaskWithoutStatus_isHistoryWithNoDecision() {
        val scheduled = ScheduledTask(id = "old", name = "旧任务", prompt = "x")

        val mapped = TaskInboxTask.fromScheduled(scheduled, pendingDecisionId = null)

        assertNull(mapped.lastStatus)
        assertNull(mapped.pendingDecisionId)
        val projection = TaskInboxProjection.build(listOf(mapped))
        assertEquals(listOf("old"), projection.history.map { it.id })
        assertTrue(projection.needsAttention.isEmpty())
    }

    @Test
    fun counts_areDerivedFromGroups() {
        val projection = TaskInboxProjection.build(
            listOf(
                task("waiting", ScheduledTaskRunStatus.WAITING_FOR_DECISION, pendingDecisionId = "d-1"),
                task("unknown", ScheduledTaskRunStatus.UNKNOWN_RESULT, pendingDecisionId = "d-2"),
                task("running", ScheduledTaskRunStatus.RUNNING),
                task("done", ScheduledTaskRunStatus.DELIVERED),
            ),
        )

        assertEquals(2, projection.attentionCount)
        assertEquals(1, projection.runningCount)
        assertEquals(1, projection.historyCount)
        // 队列只含真正待确认；结果未知需核对但不产生“允许/拒绝”队列项
        assertEquals(1, projection.decisionQueue.size)
    }

    @Test
    fun search_matchesTitleAndSummary_caseInsensitive_andBlankShowsAll() {
        val tasks = listOf(
            task("a", ScheduledTaskRunStatus.DELIVERED).copy(title = "每日 News"),
            task("b", ScheduledTaskRunStatus.DELIVERED).copy(summary = "检查联系人"),
        )

        assertEquals(listOf("a"), taskInboxVisible(tasks, "news").map { it.id })
        assertEquals(listOf("b"), taskInboxVisible(tasks, "联系人").map { it.id })
        assertEquals(listOf("a", "b"), taskInboxVisible(tasks, "  ").map { it.id })
        assertEquals(emptyList<TaskInboxTask>(), taskInboxVisible(tasks, "不存在"))
    }

    @Test
    fun archivedChatRun_mapsStableTaskIdAndRealResult() {
        val payload = ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload.forChatRun("conv-1", "msg-1")
        val archived = ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore.ArchivedRun(
            handoff = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.EntryHandoff(
                id = "handoff-1",
                source = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                payload = payload.toJson(),
            ),
            events = emptyList(),
            result = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.RunResult(
                runId = "run-1",
                ok = true,
                content = "真实结果摘要",
            ),
            createdAt = 1234L,
        )

        val mapped = TaskInboxTask.fromArchivedRun(archived)

        assertEquals(payload.taskId, mapped.id)
        assertEquals("run-1", mapped.runId)
        assertEquals("conv-1", mapped.conversationId)
        assertEquals(TaskInboxSource.CHAT, mapped.source)
        assertEquals(ScheduledTaskRunStatus.DELIVERED, mapped.lastStatus)
        assertEquals("真实结果摘要", mapped.summary)
    }

    @Test
    fun archivedDedicatedScheduledRunMapsToTaskId() {
        val mapped = TaskInboxTask.fromArchivedRun(archivedScheduledRun(
            ScheduledTaskSessionMode.DEDICATED,
            "dedicated-schedule",
        ))

        assertEquals(TaskInboxSource.SCHEDULED, mapped.source)
        assertEquals("schedule-2", mapped.id)
        assertFalse(mapped.isolatedScheduledRun)
    }

    @Test
    fun archivedIsolatedScheduledRunUsesRunIdAndArchiveConversationKey() {
        val mapped = TaskInboxTask.fromArchivedRun(archivedScheduledRun(
            ScheduledTaskSessionMode.ISOLATED,
            "run-2",
        ))

        assertEquals(TaskInboxSource.SCHEDULED, mapped.source)
        assertEquals("run-2", mapped.id)
        assertEquals("run-2", mapped.conversationId)
        assertTrue(mapped.isolatedScheduledRun)
    }

    private fun archivedScheduledRun(
        mode: ScheduledTaskSessionMode,
        conversationKey: String,
    ) = ai.xiaole.app.agent.runtime.archive.AgentRunArchiveStore.ArchivedRun(
            handoff = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.EntryHandoff(
                id = "handoff-2",
                source = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                payload = ai.xiaole.app.agent.runtime.archive.AgentExternalArchivePayload(
                    userText = "prompt",
                    conversationKey = conversationKey,
                    title = "计划任务",
                    adapterPayload = ScheduledTaskRunContext(
                        taskId = "schedule-2",
                        taskName = "计划任务",
                        runId = "run-2",
                        triggerSource = ai.xiaole.app.data.model.ScheduledTaskTriggerSource.SCHEDULE,
                        deliveryMode = ai.xiaole.app.data.model.ScheduledTaskDeliveryMode.ALWAYS,
                        sessionMode = mode,
                        capabilities = ai.xiaole.app.data.model.ScheduledTaskCapabilities(),
                        memo = "",
                        scheduledForAt = null,
                        startedAt = 1000L,
                    ).toAdapterPayload(),
                ).toJson(),
            ),
            events = emptyList(),
            result = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.RunResult(
                runId = "run-2",
                ok = true,
                content = "结果",
            ),
            createdAt = 2000L,
        )

    @Test
    fun manualAndScheduleSources_areDistinguished() {
        val projection = TaskInboxProjection.build(
            listOf(
                task("s", ScheduledTaskRunStatus.RUNNING),
                task("c", ScheduledTaskRunStatus.RUNNING).copy(source = TaskInboxSource.CHAT),
                task("sys", ScheduledTaskRunStatus.RUNNING).copy(source = TaskInboxSource.SYSTEM),
            ),
        )

        assertEquals(TaskInboxSource.SCHEDULED, projection.inProgress[0].source)
        assertEquals(TaskInboxSource.CHAT, projection.inProgress[1].source)
        assertEquals(TaskInboxSource.SYSTEM, projection.inProgress[2].source)
    }

    @Test
    fun completedRuntimeResult_isMarkedForAcknowledgement() {
        val mapped = TaskInboxTask.fromCompletedRun(
            ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.CompletedRun(
                handoff = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.EntryHandoff(
                    id = "handoff-2",
                    source = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                    payload = ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
                        .forChatRun("conv-2", "message-2")
                        .toJson(),
                ),
                result = ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire.RunResult(
                    runId = "run-2",
                    ok = true,
                    content = "完成",
                ),
                createdAt = 2000L,
            ),
        )

        assertTrue(mapped.acknowledgeRuntimeResult)
        assertEquals("conv-2", mapped.conversationId)
        assertEquals(ScheduledTaskRunStatus.DELIVERED, mapped.lastStatus)
    }

    @Test
    fun mergedChatTaskPreservesPendingDecisionAndUnacknowledgedResult() {
        val active = task("chat-task", ScheduledTaskRunStatus.RUNNING).copy(
            source = TaskInboxSource.CHAT,
            runId = "run-1",
        )
        val waiting = active.copy(
            lastStatus = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
            pendingDecisionId = "decision-1",
        )
        val completed = active.copy(
            lastStatus = ScheduledTaskRunStatus.DELIVERED,
            acknowledgeRuntimeResult = true,
            summary = "complete result",
        )
        val archived = active.copy(
            lastStatus = ScheduledTaskRunStatus.DELIVERED,
            acknowledgeRuntimeResult = false,
            summary = "archive result",
        )

        val mergedWaiting = mergeTaskInboxTasks(listOf(active, waiting)).single()
        val mergedCompleted = mergeTaskInboxTasks(listOf(archived, completed)).single()

        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, mergedWaiting.lastStatus)
        assertEquals("decision-1", mergedWaiting.pendingDecisionId)
        assertEquals("complete result", mergedCompleted.summary)
        assertTrue(mergedCompleted.acknowledgeRuntimeResult)
    }
}
