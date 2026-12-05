package ai.xiaole.app.agent.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemSurfaceProjectionTest {
    // ── S02：待确认通知文案、路由与安全边界 ──────────────────────────────

    @Test
    fun paymentDecisionNotificationRoutesToDecisionAndNeverOffersApproval() {
        val notice = PendingDecisionNotice(
            decisionId = "dec-pay",
            taskId = "task-1",
            runId = "run-1",
            actionScope = "向商户支付 88 元",
            risk = DecisionRisk.PAYMENT,
            conversationId = "conv-7",
            destination = DecisionDestination.CONVERSATION,
        )

        val ui = DecisionNotificationProjection.project(notice)

        assertEquals("dec-pay", ui.decisionId)
        assertEquals("conv-7", ui.conversationId)
        assertEquals(DecisionDestination.CONVERSATION, ui.destination)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S02_TITLE), ui.title)
        assertEquals(SurfaceText.Literal("向商户支付 88 元"), ui.body)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S02_ACTION), ui.actionLabel)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S02_RISK_NOTICE), ui.riskNotice)
        assertTrue(ui.requiresInAppConfirmation)
        // 通知只负责把人带到决策点；不存在任何"允许/通过/自动批准"动作。
        assertFalse(ui.actionLabel.resolveTextForTest().contains("允许"))
        assertFalse(ui.actionLabel.resolveTextForTest().contains("通过"))
        assertFalse(ui.title.resolveTextForTest().contains("允许"))
    }

    @Test
    fun scheduledDecisionWithoutConversationFallsBackToExistingTaskRoute() {
        val ui = DecisionNotificationProjection.project(
            PendingDecisionNotice(
                decisionId = "dec-scheduled",
                taskId = "scheduled-9",
                runId = "run-9",
                actionScope = "发送日报",
                destination = DecisionDestination.SCHEDULED_TASK,
            ),
        )

        assertEquals(DecisionDestination.SCHEDULED_TASK, ui.destination)
        assertEquals("scheduled-9", ui.taskId)
        assertNull(ui.conversationId)
    }

    @Test
    fun decisionLedgerPublishesEachDecisionOnceAndCancelsResolvedOnes() {
        val ledger = DecisionNotificationLedger()
        val first = decisionNotice("dec-1")
        val second = decisionNotice("dec-2")

        val initial = ledger.reconcile(listOf(first, second))
        assertEquals(listOf("dec-1", "dec-2"), initial.publish.map { it.decisionId })
        assertTrue(initial.cancelIds.isEmpty())

        val unchanged = ledger.reconcile(listOf(second, first))
        assertTrue(unchanged.publish.isEmpty())
        assertTrue(unchanged.cancelIds.isEmpty())

        val resolved = ledger.reconcile(listOf(second))
        assertTrue(resolved.publish.isEmpty())
        assertEquals(listOf("dec-1"), resolved.cancelIds)

        val updated = ledger.reconcile(listOf(second.copy(actionScope = "发送修正后的日报")))
        assertEquals(listOf("dec-2"), updated.publish.map { it.decisionId })
    }

    // ── S05：唯一常驻聚合、逐 Run 停止与诚实的停止中 ────────────────────

    @Test
    fun singleBusyRunKeepsCurrentStatusAndOffersOneStopAction() {
        val aggregate = requireNotNull(
            BusyAggregateUi.from(
                listOf(
                    BusyRun(
                        id = "run:1",
                        statusLabel = SurfaceText.Resource(SystemSurfaceText.OVERLAY_REASONING),
                    ),
                ),
            ),
        )

        assertEquals(1, aggregate.total)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.OVERLAY_REASONING), aggregate.title)
        assertEquals(listOf("run:1"), aggregate.stopActions.map { it.id })
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S05_STOP_RUN), aggregate.stopActions.single().label)
        assertNull(aggregate.stopAll)
        assertFalse(aggregate.isStopping)
    }

    @Test
    fun multipleBusyRunsListEachRunAndExposeStopAllImpactScope() {
        val aggregate = requireNotNull(
            BusyAggregateUi.from(
                listOf(
                    BusyRun("run:1", label = "整理目录"),
                    BusyRun("run:2", label = "生成周报"),
                    BusyRun("run:3", label = "同步日历"),
                ),
            ),
        )

        assertEquals(SurfaceText.Resource(SystemSurfaceText.S05_TITLE_MULTI, listOf("3")), aggregate.title)
        assertEquals(3, aggregate.rows.size)
        assertEquals(listOf("整理目录", "生成周报", "同步日历"), aggregate.rows.map { (it.label as SurfaceText.Literal).value })
        assertEquals(
            listOf("run:1", "run:2", "run:3"),
            aggregate.stopActions.map { it.id },
        )
        assertEquals(
            SurfaceText.Resource(SystemSurfaceText.S05_STOP_ALL, listOf("3")),
            aggregate.stopAll?.label,
        )
        assertEquals(
            SurfaceText.Resource(SystemSurfaceText.S05_IMPACT, listOf("3")),
            aggregate.impact,
        )
        val impact = aggregate.impact as SurfaceText.Resource
        assertEquals(SystemSurfaceText.S05_IMPACT, impact.key)
        assertEquals(listOf("3"), impact.args)
    }

    @Test
    fun stoppingRunStaysStoppingUntilWorkerConfirmsAndOffersNoFakeSuccess() {
        val aggregate = requireNotNull(
            BusyAggregateUi.from(
                listOf(
                    BusyRun("run:1", label = "整理目录"),
                    BusyRun("run:2", label = "生成周报", isStopping = true),
                ),
            ),
        )

        assertEquals(SurfaceText.Resource(SystemSurfaceText.S05_STOPPING), aggregate.rows[1].status)
        assertEquals(listOf("run:1"), aggregate.stopActions.map { it.id })
        // 正在停止的 Run 不能被再次点停止；也不能显示"已停止"。
        assertFalse(aggregate.stopActions.any { it.id == "run:2" })
        assertFalse(aggregate.rows.any { row ->
            (row.status as? SurfaceText.Resource)?.key == SystemSurfaceText.S05_STOPPED
        })
        assertEquals(
            SurfaceText.Resource(SystemSurfaceText.S05_STOP_ALL, listOf("1")),
            aggregate.stopAll?.label,
        )
    }

    @Test
    fun allRunsStoppingShowsAggregateStoppingWithoutStopActions() {
        val aggregate = requireNotNull(
            BusyAggregateUi.from(
                listOf(
                    BusyRun("run:1", isStopping = true),
                    BusyRun("run:2", isStopping = true),
                ),
            ),
        )

        assertTrue(aggregate.isStopping)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S05_TITLE_STOPPING, listOf("2")), aggregate.title)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S05_SUMMARY_STOPPING), aggregate.summary)
        assertTrue(aggregate.stopActions.isEmpty())
        assertNull(aggregate.stopAll)
    }

    // ── D12：通知不可用兜底与结果可发现性 ───────────────────────────────

    @Test
    fun fallbackBarAppearsWhenNotificationsDeniedDuringBackgroundWork() {
        val bar = NotificationFallbackProjection.project(
            notificationsEnabled = false,
            executionActive = true,
            s05Dismissed = false,
        )

        assertTrue(bar.visible)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.D12_DENIED), bar.message)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.D12_ACTION_ENABLE), bar.actionLabel)
        assertEquals(FallbackAction.OPEN_NOTIFICATION_SETTINGS, bar.action)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.D12_RETAINED), bar.supporting)
    }

    @Test
    fun fallbackBarAlsoTakesOverAfterS05IsDismissed() {
        val bar = NotificationFallbackProjection.project(
            notificationsEnabled = true,
            executionActive = true,
            s05Dismissed = true,
        )

        assertTrue(bar.visible)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.D12_DISMISSED), bar.message)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.D12_ACTION_OPEN), bar.actionLabel)
        assertEquals(FallbackAction.OPEN_APP, bar.action)
    }

    @Test
    fun fallbackBarIsNotShownWhenNothingIsRunningOrNotificationIsHealthy() {
        assertFalse(
            NotificationFallbackProjection.project(
                notificationsEnabled = false,
                executionActive = false,
                s05Dismissed = false,
            ).visible,
        )
        assertFalse(
            NotificationFallbackProjection.project(
                notificationsEnabled = true,
                executionActive = true,
                s05Dismissed = false,
            ).visible,
        )
    }

    // ── S06：悬浮助手汇入待决策、当前任务与权限健康 ─────────────────────

    @Test
    fun assistantSurfaceShowsPendingDecisionCurrentTaskAndMissingPermission() {
        val ui = AssistantSurfaceProjection.project(
            AssistantSurfaceInput(
                pendingDecisions = listOf(
                    AssistantPendingDecision(
                        decisionId = "dec-1",
                        conversationId = "conv-1",
                        destination = DecisionDestination.CONVERSATION,
                        actionScope = "发送消息",
                    ),
                ),
                currentTasks = listOf(AssistantTask("run-1", "整理目录", stopping = false)),
                health = AssistantPermissionHealth(
                    overlayGranted = true,
                    microphoneGranted = false,
                    notificationsGranted = true,
                ),
                command = AssistantCommandState.Waiting,
            ),
        )

        assertEquals("dec-1", ui.pendingDecisions.single().decisionId)
        assertEquals(DecisionDestination.CONVERSATION, ui.pendingDecisions.single().destination)
        assertEquals("整理目录", (ui.currentTasks.single().label as SurfaceText.Literal).value)
        assertEquals(
            SystemSurfaceText.S06_PERMISSION_MIC,
            (ui.permissionRows.single().label as SurfaceText.Resource).key,
        )
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_ACTION_ENABLE), ui.permissionRows.single().actionLabel)
        assertFalse(ui.permissionsOk)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_WAITING), ui.feedback)
    }

    @Test
    fun assistantSurfaceKeepsHonestEmptyRowsAndHidesMissingPermissionsWhenHealthy() {
        val ui = AssistantSurfaceProjection.project(
            AssistantSurfaceInput(
                health = AssistantPermissionHealth(
                    overlayGranted = true,
                    microphoneGranted = true,
                    notificationsGranted = true,
                ),
                command = AssistantCommandState.Idle,
            ),
        )

        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_PENDING_EMPTY), ui.pendingEmpty)
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_CURRENT_EMPTY), ui.currentEmpty)
        assertTrue(ui.permissionRows.isEmpty())
        assertTrue(ui.permissionsOk)
        assertNull(ui.feedback)
    }

    @Test
    fun assistantCommandFeedbackDistinguishesCreatedWaitingSendingAndFailure() {
        fun feedback(state: AssistantCommandState): SurfaceText? =
            AssistantSurfaceProjection.project(AssistantSurfaceInput(command = state)).feedback

        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_SENDING), feedback(AssistantCommandState.Sending))
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_CREATED), feedback(AssistantCommandState.Created))
        assertEquals(SurfaceText.Resource(SystemSurfaceText.S06_WAITING), feedback(AssistantCommandState.Waiting))
        assertEquals(
            SurfaceText.Resource(SystemSurfaceText.S06_FAILED, listOf("网络异常")),
            feedback(AssistantCommandState.Failed("网络异常")),
        )
    }

    private fun decisionNotice(id: String) = PendingDecisionNotice(
        decisionId = id,
        taskId = "task-$id",
        runId = "run-$id",
        actionScope = "发送消息 $id",
        destination = DecisionDestination.APP_HOME,
    )
}

private fun SurfaceText.resolveTextForTest(): String = when (this) {
    is SurfaceText.Literal -> value
    is SurfaceText.Resource -> key
}
