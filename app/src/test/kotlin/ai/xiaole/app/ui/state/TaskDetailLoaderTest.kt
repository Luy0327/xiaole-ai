package ai.xiaole.app.ui.state

import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision
import ai.xiaole.app.agent.runtime.archive.AgentRunCheckpointStore
import ai.xiaole.app.agent.runtime.ipc.AgentUiHandoffPayload
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import ai.xiaole.app.agent.runtime.receipt.AgentActionReceipt
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.model.TaskDetailUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDetailLoaderTest {
    @Test
    fun activeIsolatedScheduledRunWithoutCheckpointUsesRunIdAsTaskIdentity() {
        val records = taskDetailRecordsFromSources(
            activeRuns = listOf(
                AgentRuntimeWire.ActiveRunSnapshot(
                    runId = "scheduled-run",
                    conversationId = "isolated-conversation",
                    handoffSource = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                ),
            ),
            checkpoints = emptyList(),
            completedRuns = emptyList(),
            archivedRuns = emptyList(),
        )

        assertEquals("scheduled-run", records.single().sourceTaskId)
        assertEquals("scheduled_task", records.single().sourceType)
    }

    @Test
    fun chatSourceDoesNotResolveSameIdFromSystemOrScheduledSource() {
        val result = resolveTaskDetail(
            sourceType = "chat",
            sourceTaskId = "shared-id",
            runId = null,
            records = listOf(
                record(source = "system", taskId = "shared-id", runId = "system-run"),
                record(source = "scheduled_task", taskId = "shared-id", runId = "scheduled-run"),
                record(source = "chat", taskId = "shared-id", runId = "chat-run"),
            ),
        )

        assertEquals("chat-run", (result as TaskDetailUiState.Ready).detail.runId)
    }

    @Test
    fun explicitRunIdSelectsRequestedRunInsideGroupedChatTask() {
        val records = listOf(
            record(source = "chat", taskId = "task", runId = "older", createdAt = 100),
            record(source = "chat", taskId = "task", runId = "newer", createdAt = 200),
        )

        val explicit = resolveTaskDetail("chat", "task", "older", records)
        val latest = resolveTaskDetail("chat", "task", null, records)

        assertEquals("older", (explicit as TaskDetailUiState.Ready).detail.runId)
        assertEquals("newer", (latest as TaskDetailUiState.Ready).detail.runId)
    }

    @Test
    fun groupedChatDetailIncludesEachRunInItsTimeline() {
        val state = resolveTaskDetail(
            "chat", "task", null,
            listOf(
                record(source = "chat", taskId = "task", runId = "older", createdAt = 100, summary = "old result"),
                record(source = "chat", taskId = "task", runId = "newer", createdAt = 200, summary = "new result"),
            ),
        ) as TaskDetailUiState.Ready

        assertEquals("newer", state.detail.runId)
        assertEquals(listOf("newer", "older"), state.detail.timeline.map { it.runId })
        assertEquals(listOf("new result", "old result"), state.detail.timeline.map { it.summary })
    }

    @Test
    fun latestRunSelectionUsesLegacyChatTaskIdForOldPayloads() {
        val legacyId = ai.xiaole.app.agent.runtime.ChatTaskId.legacyFallback("conversation", "legacy-run")
        val state = resolveTaskDetail(
            "chat", legacyId, null,
            listOf(record(source = "chat", taskId = legacyId, runId = "legacy-run")),
        ) as TaskDetailUiState.Ready

        assertEquals("legacy-run", state.detail.runId)
    }

    @Test
    fun activeRunProjectsRunningWithoutInventedProgress() {
        val state = resolveTaskDetail(
            "chat",
            "task",
            null,
            listOf(record(source = "chat", taskId = "task", runId = "active", status = ScheduledTaskRunStatus.RUNNING)),
        ) as TaskDetailUiState.Ready

        assertEquals(ScheduledTaskRunStatus.RUNNING, state.detail.status)
        assertNull(state.detail.progressPercent)
        assertNull(state.detail.completedSteps)
    }

    @Test
    fun completedResultTakesPrecedenceOverArchivedSummaryForSameRun() {
        val state = resolveTaskDetail(
            "chat",
            "task",
            "run",
            listOf(
                record(source = "chat", taskId = "task", runId = "run", summary = "archive", origin = TaskDetailOrigin.ARCHIVED),
                record(source = "chat", taskId = "task", runId = "run", summary = "result", origin = TaskDetailOrigin.COMPLETED,
                    acknowledgeRuntimeResult = true),
            ),
        ) as TaskDetailUiState.Ready

        assertEquals("result", state.detail.summary)
        assertTrue(state.detail.acknowledgeRuntimeResult)
    }

    @Test
    fun pendingCheckpointSuppliesOnlyExistingDecisionFields() {
        val decision = PendingDecision(
            decisionId = "decision",
            taskId = "task",
            runId = "run",
            nodeId = "node",
            actionScope = "发送消息",
            onReject = OnReject.SKIP_ACTION,
        )
        val state = resolveTaskDetail(
            "chat", "task", "run",
            listOf(record(
                source = "chat",
                taskId = "task",
                runId = "run",
                conversationId = "conversation-9",
                status = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                pendingDecision = decision,
            )),
        ) as TaskDetailUiState.Ready

        assertEquals("decision", state.detail.pendingDecision?.decisionId)
        assertEquals("发送消息", state.detail.pendingDecision?.actionScope)
        assertEquals(OnReject.SKIP_ACTION, state.detail.pendingDecision?.onReject)
        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, state.detail.status)
    }

    @Test
    fun chatPendingDecisionKeepsConversationIdForDecisionNavigation() {
        val state = resolveTaskDetail(
            "chat", "task", "run",
            listOf(record(
                source = "chat",
                taskId = "task",
                runId = "run",
                conversationId = "conversation-9",
                status = ScheduledTaskRunStatus.WAITING_FOR_DECISION,
                pendingDecision = PendingDecision("decision", "task", "run", "node", "scope", OnReject.END_RUN),
            )),
        ) as TaskDetailUiState.Ready

        assertEquals("conversation-9", state.detail.conversationId)
    }

    @Test
    fun pendingDecisionCheckpointOutranksCompletedAndArchivedStatus() {
        val pending = PendingDecision("d", "task", "run", "node", "scope", OnReject.END_RUN)
        val state = resolveTaskDetail(
            "chat", "task", "run",
            listOf(
                record(source = "chat", taskId = "task", runId = "run", origin = TaskDetailOrigin.COMPLETED),
                record(source = "chat", taskId = "task", runId = "run", origin = TaskDetailOrigin.ARCHIVED),
                record(source = "chat", taskId = "task", runId = "run", origin = TaskDetailOrigin.ACTIVE,
                    status = ScheduledTaskRunStatus.WAITING_FOR_DECISION, pendingDecision = pending),
            ),
        ) as TaskDetailUiState.Ready

        assertEquals(ScheduledTaskRunStatus.WAITING_FOR_DECISION, state.detail.status)
        assertEquals("d", state.detail.pendingDecision?.decisionId)
    }

    @Test
    fun missingArchiveAndCorruptCheckpointAreNotReportedAsSuccessfulEmptyDetail() {
        val missing = resolveTaskDetail("system", "missing", null, emptyList())
        val unavailable = resolveTaskDetail(
            "chat", "task", "run",
            listOf(record(source = "chat", taskId = "task", runId = "run", checkpointAvailable = false)),
        )

        assertTrue(missing is TaskDetailUiState.Missing)
        assertTrue(unavailable is TaskDetailUiState.Unavailable)
    }

    @Test
    fun unavailableRuntimeQueryDoesNotPretendTheTaskIsMissing() {
        val state = resolveTaskDetail("chat", "task", null, emptyList(), sourcesAvailable = false)

        assertTrue(state is TaskDetailUiState.Unavailable)
    }

    @Test
    fun corruptedCheckpointDoesNotBecomeSuccessfulRunningDetail() {
        val checkpoint = AgentRunCheckpointStore.Checkpoint(
            runId = "run",
            ownerInstanceId = "owner",
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "handoff",
                source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                payload = AgentUiHandoffPayload.forChatRun("conversation", "task").toJson(),
            ),
            events = emptyList(),
            createdAt = 100,
            updatedAt = 100,
            eventsCorrupt = true,
        )
        val records = taskDetailRecordsFromSources(
            activeRuns = listOf(AgentRuntimeWire.ActiveRunSnapshot(
                runId = "run",
                conversationId = "conversation",
                handoffSource = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
            )),
            checkpoints = listOf(checkpoint),
            completedRuns = emptyList(),
            archivedRuns = emptyList(),
        )
        val state = resolveTaskDetail("chat", AgentUiHandoffPayload.from(checkpoint.handoff.payload).taskIdOrFallback("run"), "run", records)

        assertTrue(state is TaskDetailUiState.Unavailable)
    }

    @Test
    fun receiptsAreScopedByTaskAndOrderedNewestFirst() {
        val state = resolveTaskDetail(
            "chat", "task", null,
            listOf(record(source = "chat", taskId = "task", runId = "run")),
        ) as TaskDetailUiState.Ready

        val receipts = orderTaskDetailReceipts(
            taskId = "task",
            relatedRunIds = setOf("selected-run"),
            receipts = listOf(
                receipt(taskId = "other", runId = "other-run", createdAt = 300),
                receipt(taskId = "other", runId = "selected-run", createdAt = 250),
                receipt(taskId = "task", runId = "older-run", createdAt = 100),
                receipt(taskId = "task", runId = "newer-run", createdAt = 200),
            ),
        )

        assertEquals("run", state.detail.runId)
        assertEquals(listOf(250L, 200L, 100L), receipts.map { it.createdAt })
        assertEquals("receipt-250", receipts.first().id)
        assertEquals("summary-250", receipts.first().summary)
        assertEquals(ActionRisk.LOW, receipts.first().risk)
    }

    @Test
    fun systemReceiptsAreAssociatedByRunWhenTaskIdUsesConversationKey() {
        val receipts = orderTaskDetailReceipts(
            taskId = "system-conversation-key",
            relatedRunIds = setOf("system-run"),
            receipts = listOf(
                receipt(taskId = "system-run", runId = "system-run", createdAt = 200),
                receipt(taskId = "another-run", runId = "another-run", createdAt = 300),
            ),
        )

        assertEquals(listOf("system-run"), receipts.map { it.runId })
    }

    private fun record(
        source: String = "chat",
        taskId: String,
        runId: String,
        createdAt: Long = 100,
        status: ScheduledTaskRunStatus = ScheduledTaskRunStatus.DELIVERED,
        summary: String = "summary",
        origin: TaskDetailOrigin = TaskDetailOrigin.ARCHIVED,
        acknowledgeRuntimeResult: Boolean = false,
        pendingDecision: PendingDecision? = null,
        checkpointAvailable: Boolean = true,
        conversationId: String? = null,
    ) = TaskDetailRecord(
        sourceType = source,
        sourceTaskId = taskId,
        runId = runId,
        title = taskId,
        status = status,
        createdAt = createdAt,
        summary = summary,
        origin = origin,
        acknowledgeRuntimeResult = acknowledgeRuntimeResult,
        pendingDecision = pendingDecision,
        checkpointAvailable = checkpointAvailable,
        conversationId = conversationId,
    )

    private fun receipt(taskId: String, runId: String, createdAt: Long) = AgentActionReceipt(
        id = "receipt-$createdAt",
        runId = runId,
        taskId = taskId,
        decisionId = null,
        toolName = "tool",
        domain = AutonomyDomain.LOCAL_FILES,
        risk = ActionRisk.LOW,
        reversible = true,
        target = null,
        summary = "summary-$createdAt",
        createdAt = createdAt,
    )
}
