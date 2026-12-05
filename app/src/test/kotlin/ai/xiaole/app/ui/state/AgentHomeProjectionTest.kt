package ai.xiaole.app.ui.state

import ai.xiaole.app.ui.model.HomeRunStatus
import ai.xiaole.app.ui.model.HomeRunUi
import ai.xiaole.app.ui.model.HomeAutonomyLabel
import ai.xiaole.app.ui.model.HomeAutonomyRule
import ai.xiaole.app.ui.model.HomeAutonomyUi
import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi
import ai.xiaole.app.ui.model.HomeDelegableDomain
import ai.xiaole.app.ui.model.HomePresenceMode
import ai.xiaole.app.ui.model.HomeShortcutUi
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentHomeProjectionTest {
    @Test
    fun aggregateKeepsAttentionRunsAndSelectsUnknownResultFirst() {
        val runs = listOf(
            homeRun("ordinary", HomeRunStatus.RUNNING),
            homeRun("failed", HomeRunStatus.FAILED),
            homeRun("permission", HomeRunStatus.AWAITING_PERMISSION),
            homeRun("interrupted", HomeRunStatus.INTERRUPTED),
            homeRun("unknown", HomeRunStatus.UNKNOWN_RESULT),
        )

        val aggregate = HomeDashboardProjection.aggregate(runs, pendingDecisionCount = 0)!!

        assertEquals(5, aggregate.count)
        assertEquals("unknown", aggregate.spotlight.runId)
        assertEquals(runs, aggregate.runs)
    }

    @Test
    fun aggregateShowsDecisionAheadOfPermissionAndKeepsStoppingOrthogonal() {
        val stopping = homeRun("run", HomeRunStatus.RUNNING).copy(stopping = true)
        val aggregate = HomeDashboardProjection.aggregate(
            listOf(homeRun("permission", HomeRunStatus.AWAITING_PERMISSION), stopping),
            pendingDecisionCount = 0,
        )!!

        assertEquals(HomeRunStatus.RUNNING, aggregate.runs.last().status)
        assertEquals(true, aggregate.runs.last().stopping)
        assertEquals(false, aggregate.runs.last().canStop)
        assertEquals("permission", aggregate.spotlight.runId)
    }

    @Test
    fun runtimeSnapshotProjectionKeepsStoppingAsSeparateFlag() {
        val run = HomeDashboardProjection.activeRun(
            snapshot = AgentRuntimeWire.ActiveRunSnapshot(
                runId = "run",
                conversationId = "conversation",
                phase = AgentRuntimeWire.RunPhase.Running,
                operation = "chat",
            ),
            stopping = true,
            completedSteps = null,
        )

        assertEquals(HomeRunStatus.RUNNING, run.status)
        assertEquals(true, run.stopping)
        assertEquals(false, run.canStop)
        assertEquals(null, run.completedSteps)
    }

    @Test
    fun decisionQueueDefersHeadWithoutDroppingSingleWaitingDecision() {
        val first = decision("first", requestedAt = 10L)
        val second = decision("second", requestedAt = 20L)
        val initial = HomeDashboardProjection.orderDecisions(listOf(second, first))

        assertEquals(listOf("first", "second"), initial.map { it.decisionId })
        assertEquals(listOf("second", "first"), HomeDashboardProjection.deferHead(initial).map { it.decisionId })
        assertEquals(listOf(first), HomeDashboardProjection.deferHead(listOf(first)))
    }

    @Test
    fun newDecisionsAppendWithoutReorderingExistingQueue() {
        val older = decision("older", 10L)
        val newer = decision("newer", 20L)
        val appended = decision("appended", 5L)

        val result = HomeDashboardProjection.reconcileDecisionQueue(listOf(newer, older), listOf(appended, older, newer))

        assertEquals(listOf("newer", "older", "appended"), result.map { it.decisionId })
    }

    @Test
    fun presencePrioritizesPendingDecisionThenWorkingThenIdle() {
        assertEquals(HomePresenceMode.NEEDS_DECISION, HomeDashboardProjection.presence(2, 1).mode)
        assertEquals(HomePresenceMode.WORKING, HomeDashboardProjection.presence(2, 0).mode)
        assertEquals(HomePresenceMode.IDLE, HomeDashboardProjection.presence(0, 0).mode)
    }

    @Test
    fun autonomyLabelIsDerivedFromFourDelegableDomainsOnly() {
        val allConfirm = HomeAutonomyUi(emptyMap())
        assertEquals(HomeAutonomyLabel.EveryTime, HomeDashboardProjection.autonomyLabel(allConfirm))
        val partial = HomeAutonomyUi(mapOf(HomeDelegableDomain.LOCAL_FILES to HomeAutonomyRule.AUTO))
        assertEquals(
            HomeAutonomyLabel.Partial(listOf(HomeDelegableDomain.LOCAL_FILES)),
            HomeDashboardProjection.autonomyLabel(partial),
        )
        val allAuto = HomeAutonomyUi(HomeDelegableDomain.entries.associateWith { HomeAutonomyRule.AUTO })
        assertEquals(HomeAutonomyLabel.AllAutomatic, HomeDashboardProjection.autonomyLabel(allAuto))
    }

    @Test
    fun autonomyPolicyAndHomeUseTheSameFourDomainFacts() {
        val policy = ai.xiaole.app.autonomy.AutonomyPolicy()
            .withRule(ai.xiaole.app.autonomy.AutonomyDomain.LOCAL_FILES, ai.xiaole.app.autonomy.AutonomyRule.AUTO)
            .withRule(ai.xiaole.app.autonomy.AutonomyDomain.BACKGROUND_CONTROL, ai.xiaole.app.autonomy.AutonomyRule.AUTO)

        val projected = HomeDashboardProjection.autonomy(policy)

        assertEquals(HomeAutonomyRule.AUTO, projected.rules[HomeDelegableDomain.LOCAL_FILES])
        assertEquals(HomeAutonomyRule.AUTO, projected.rules[HomeDelegableDomain.BACKGROUND_CONTROL])
        assertEquals(HomeAutonomyRule.CONFIRM, projected.rules[HomeDelegableDomain.SYSTEM_SETTINGS])
        assertEquals(4, projected.rules.size)
    }

    @Test
    fun unreadCompletionStackContainsUnreadOnlyAndNewestFirst() {
        val older = completion("older", 10L, unread = true)
        val read = completion("read", 20L, unread = false)
        val newer = completion("newer", 30L, unread = true)

        assertEquals(listOf("newer", "older"), HomeDashboardProjection.unreadCompletions(listOf(older, read, newer)).map { it.runId })
    }

    @Test
    fun shortcutPrefillReturnsPromptWithoutChangingOrSendingIt() {
        val prompt = "整理下载目录里的 PDF"
        val shortcut = HomeShortcutUi(id = "tidy", label = "整理文件", prompt = prompt)

        assertEquals(prompt, HomeDashboardProjection.prefillText(shortcut))
    }

    private fun homeRun(runId: String, status: HomeRunStatus) = HomeRunUi(
        runId = runId,
        title = runId,
        status = status,
        currentStep = "current-$runId",
        completedSteps = null,
        stopping = false,
    )

    private fun decision(id: String, requestedAt: Long) = HomeDecisionUi(
        decisionId = id,
        taskId = "task-$id",
        runId = "run-$id",
        summary = id,
        taskTitle = "Task $id",
        sourceLabel = "Chat",
        risk = null,
        reversible = null,
        requestedAtEpochMs = requestedAt,
    )

    private fun completion(id: String, completedAt: Long, unread: Boolean) = HomeCompletionUi(
        runId = id,
        title = id,
        summary = id,
        completedAtEpochMs = completedAt,
        unread = unread,
    )
}
