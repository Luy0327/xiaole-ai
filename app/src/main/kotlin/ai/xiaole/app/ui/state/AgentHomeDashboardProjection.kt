package ai.xiaole.app.ui.state

import ai.xiaole.app.ui.model.HomeAggregateUi
import ai.xiaole.app.ui.model.HomeAutonomyLabel
import ai.xiaole.app.ui.model.HomeAutonomyRule
import ai.xiaole.app.ui.model.HomeAutonomyUi
import ai.xiaole.app.ui.model.HomeCompletionUi
import ai.xiaole.app.ui.model.HomeDecisionUi
import ai.xiaole.app.ui.model.HomeDelegableDomain
import ai.xiaole.app.ui.model.HomePresenceMode
import ai.xiaole.app.ui.model.HomePresenceUi
import ai.xiaole.app.ui.model.HomeRunStatus
import ai.xiaole.app.ui.model.HomeRunUi
import ai.xiaole.app.ui.model.HomeShortcutUi
import ai.xiaole.app.agent.runtime.ipc.AgentRuntimeWire

/** P10 只读投影。输入均为 Runtime/Scheduler/归档事实的 UI 快照，不拥有或推进执行状态。 */
internal object HomeDashboardProjection {
    fun aggregate(runs: List<HomeRunUi>, pendingDecisionCount: Int): HomeAggregateUi? {
        if (runs.isEmpty()) return null
        val spotlight = runs.withIndex().minByOrNull { (index, run) ->
            ATTENTION_PRIORITY.getValue(run.status) * (runs.size + 1) + index
        }!!.value
        return HomeAggregateUi(
            count = runs.size,
            spotlight = spotlight,
            runs = runs,
            pendingDecisionCount = pendingDecisionCount,
        )
    }

    fun presence(activeCount: Int, pendingDecisionCount: Int): HomePresenceUi {
        val safeActiveCount = activeCount.coerceAtLeast(0)
        val safeDecisionCount = pendingDecisionCount.coerceAtLeast(0)
        return HomePresenceUi(
            mode = when {
                safeDecisionCount > 0 -> HomePresenceMode.NEEDS_DECISION
                safeActiveCount > 0 -> HomePresenceMode.WORKING
                else -> HomePresenceMode.IDLE
            },
            activeCount = safeActiveCount,
            pendingDecisionCount = safeDecisionCount,
        )
    }

    /** 时间戳齐全时按等待最久优先；缺时间戳时保留事实源顺序，不推测时间。 */
    fun orderDecisions(decisions: List<HomeDecisionUi>): List<HomeDecisionUi> =
        decisions.withIndex()
            .sortedWith(compareBy<IndexedValue<HomeDecisionUi>>(
                { it.value.requestedAtEpochMs ?: Long.MAX_VALUE },
                { it.index },
            ))
            .map { it.value }

    /** “稍后”把队头放到队尾；仅剩一条时仍保留等待中的 Decision。 */
    fun deferHead(queue: List<HomeDecisionUi>): List<HomeDecisionUi> =
        if (queue.size < 2) queue else queue.drop(1) + queue.first()

    /** 已展示队列保持稳定；新来的决策追加到尾部，已处理决策移除。 */
    fun reconcileDecisionQueue(
        current: List<HomeDecisionUi>,
        latest: List<HomeDecisionUi>,
    ): List<HomeDecisionUi> {
        val latestById = latest.associateBy(HomeDecisionUi::decisionId).toMutableMap()
        val retained = current.mapNotNull { latestById.remove(it.decisionId) }
        return retained + orderDecisions(latestById.values.toList())
    }

    /** P10/P63 同源：只投影四个可委托域；联网与支付不进入该标签。 */
    fun autonomy(policy: ai.xiaole.app.autonomy.AutonomyPolicy): HomeAutonomyUi = HomeAutonomyUi(
        rules = DELEGABLE_DOMAIN_ORDER.associateWith { homeDomain ->
            val domain = ai.xiaole.app.autonomy.AutonomyDomain.valueOf(homeDomain.name)
            when (policy.ruleFor(domain)) {
                ai.xiaole.app.autonomy.AutonomyRule.AUTO -> HomeAutonomyRule.AUTO
                ai.xiaole.app.autonomy.AutonomyRule.CONFIRM -> HomeAutonomyRule.CONFIRM
            }
        },
    )

    fun autonomyLabel(autonomy: HomeAutonomyUi): HomeAutonomyLabel {
        val automatic = DELEGABLE_DOMAIN_ORDER.filter { autonomy.rules[it] == HomeAutonomyRule.AUTO }
        return when (automatic.size) {
            0 -> HomeAutonomyLabel.EveryTime
            DELEGABLE_DOMAIN_ORDER.size -> HomeAutonomyLabel.AllAutomatic
            else -> HomeAutonomyLabel.Partial(automatic)
        }
    }

    fun unreadCompletions(completions: List<HomeCompletionUi>): List<HomeCompletionUi> =
        completions.filter(HomeCompletionUi::unread).sortedByDescending(HomeCompletionUi::completedAtEpochMs)

    fun prefillText(shortcut: HomeShortcutUi): String = shortcut.prompt

    /** Runtime 运行快照只读投影；停止请求是与状态分离的正交标志。 */
    fun activeRun(
        snapshot: AgentRuntimeWire.ActiveRunSnapshot,
        stopping: Boolean,
        pendingDecision: Boolean = false,
        title: String? = null,
        currentStep: String? = null,
        completedSteps: Int? = null,
    ): HomeRunUi = HomeRunUi(
        runId = snapshot.runId,
        title = title?.takeIf(String::isNotBlank) ?: snapshot.operation,
        status = when {
            pendingDecision -> HomeRunStatus.AWAITING_DECISION
            snapshot.phase == AgentRuntimeWire.RunPhase.Paused -> HomeRunStatus.PAUSED
            snapshot.phase == AgentRuntimeWire.RunPhase.Preparing ||
                snapshot.phase == AgentRuntimeWire.RunPhase.WaitingForGui -> HomeRunStatus.QUEUED
            else -> HomeRunStatus.RUNNING
        },
        currentStep = currentStep,
        completedSteps = completedSteps?.coerceAtLeast(0),
        stopping = stopping,
    )

    private val DELEGABLE_DOMAIN_ORDER = listOf(
        HomeDelegableDomain.LOCAL_FILES,
        HomeDelegableDomain.SYSTEM_SETTINGS,
        HomeDelegableDomain.EXTERNAL_ACTIONS,
        HomeDelegableDomain.BACKGROUND_CONTROL,
    )

    private val ATTENTION_PRIORITY = mapOf(
        HomeRunStatus.UNKNOWN_RESULT to 0,
        HomeRunStatus.AWAITING_DECISION to 1,
        HomeRunStatus.FAILED to 2,
        HomeRunStatus.INTERRUPTED to 2,
        HomeRunStatus.AWAITING_PERMISSION to 3,
        HomeRunStatus.RETRYING to 5,
        HomeRunStatus.RUNNING to 6,
        HomeRunStatus.QUEUED to 7,
        HomeRunStatus.PAUSED to 8,
        HomeRunStatus.PARTIAL to 9,
        HomeRunStatus.SUCCEEDED to 10,
        HomeRunStatus.SKIPPED to 11,
        HomeRunStatus.CANCELLED to 12,
    )
}
