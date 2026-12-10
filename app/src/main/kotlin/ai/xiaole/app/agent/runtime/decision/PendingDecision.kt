package ai.xiaole.app.agent.runtime.decision

/**
 * Decision 持久化最小元数据（design_draft §5.1.1 R29/R30）。
 *
 * 完整视图契约（风险/可逆性/证据/备选）由呈现层按 §5.1 渲染时补全；
 * 这里只保存跨进程恢复所必需的六个字段，不复制 Task/Run 状态。
 */
internal data class PendingDecision(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val nodeId: String,
    /** 具体动作与目标范围的稳定描述（如"向联系人 A 发送消息"）。 */
    val actionScope: String,
    val onReject: OnReject,
)

/** onReject 显式二选一（§5.1）：禁止含糊的"驳回/终止分支"。 */
internal enum class OnReject {
    /** 不执行并结束本次运行。 */
    END_RUN,

    /** 跳过此动作并继续。 */
    SKIP_ACTION,
}

internal enum class DecisionOutcome { ALLOW, REJECT }

internal data class DecisionResolution(
    val decisionId: String,
    val outcome: DecisionOutcome,
    val resolvedAt: Long,
    /** 用户填写的可选理由（P1 任务详情内联决策）；仅随拒绝回传给模型，旧记录缺省为 null。 */
    val reason: String? = null,
)

/** 拒绝理由归一化：去首尾空格，空白视为未填写。所有裁决入口共用，避免各处规则漂移。 */
internal fun normalizeDecisionReason(reason: String?): String? = reason?.trim()?.takeIf { it.isNotEmpty() }

/**
 * resolution 幂等台账（R30）：同一 decisionId 只接受第一次裁决，
 * 重复"允许/拒绝"（含来自其他渲染面的迟到点击）不得二次续行或二次终止。
 */
internal class DecisionResolutionLedger {
    private val resolved = LinkedHashMap<String, DecisionResolution>()

    /** true = 首次裁决被接受；false = 重复裁决被忽略。 */
    fun resolve(resolution: DecisionResolution): Boolean {
        if (resolved.containsKey(resolution.decisionId)) return false
        resolved[resolution.decisionId] = resolution
        return true
    }

    fun isResolved(decisionId: String): Boolean = resolved.containsKey(decisionId)

    fun outcomeOf(decisionId: String): DecisionOutcome? = resolved[decisionId]?.outcome
}

/**
 * R30 原子顺序门：Decision event + 续行状态必须**先持久化成功**，才允许发布待确认。
 * 持久化失败时不发布、不落任何"等待中"视图，避免重启后出现无法恢复的悬挂决策。
 */
internal class PendingDecisionGate(
    private val persist: (PendingDecision) -> Boolean,
    private val publish: (PendingDecision) -> Unit,
) {
    fun request(decision: PendingDecision): Boolean {
        if (!persist(decision)) return false
        publish(decision)
        return true
    }
}
