package ai.xiaole.app.ui.components.decision

import androidx.compose.runtime.Immutable
import ai.xiaole.app.agent.runtime.decision.DecisionOutcome
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.agent.runtime.decision.PendingDecision

/** R23 shared presentation projection. Missing Runtime facts remain absent, never guessed. */
@Immutable
internal data class DecisionUiState(
    val decisionId: String,
    val taskId: String,
    val runId: String,
    val nodeId: String,
    val actionDescription: String,
    val impactScope: String? = null,
    val riskLevel: DecisionRiskLevelUi? = null,
    val reversible: Boolean? = null,
    val compensationAdvice: String? = null,
    val policyEvaluation: String? = null,
    val evidenceReference: String? = null,
    val recommendedOption: String? = null,
    val alternatives: List<String> = emptyList(),
    val onReject: DecisionOnRejectUi,
    val involvesPayment: Boolean = false,
    val resolution: DecisionResolutionUi? = null,
)

internal enum class DecisionRiskLevelUi { LOW, MEDIUM, HIGH }

/** 决策风险等级映射到 §9.4 状态矩阵的风险键，形状、令牌色与常驻文字统一由矩阵给出。 */
internal fun DecisionRiskLevelUi.toRiskLevelKey(): ai.xiaole.app.ui.components.RiskLevelKey = when (this) {
    DecisionRiskLevelUi.LOW -> ai.xiaole.app.ui.components.RiskLevelKey.LOW
    DecisionRiskLevelUi.MEDIUM -> ai.xiaole.app.ui.components.RiskLevelKey.MEDIUM
    DecisionRiskLevelUi.HIGH -> ai.xiaole.app.ui.components.RiskLevelKey.HIGH
}
internal enum class DecisionOnRejectUi { END_RUN, SKIP_ACTION }
internal enum class DecisionRejectLabel { END_RUN, SKIP_ACTION }
internal enum class DecisionResolutionUi { ALLOWED, SKIPPED, ENDED_RUN }

/** These actions always require a separate confirmation; this card never supports bulk approval. */
internal val DecisionUiState.allowsOneClickBatch: Boolean get() = false

/** Long-lived automatic rules are not offered for payment or high-risk irreversible actions. */
internal val DecisionUiState.canOfferAutoRule: Boolean
    get() = !involvesPayment && !(riskLevel == DecisionRiskLevelUi.HIGH && reversible == false)

internal fun DecisionOnRejectUi.rejectLabel(): DecisionRejectLabel = when (this) {
    DecisionOnRejectUi.END_RUN -> DecisionRejectLabel.END_RUN
    DecisionOnRejectUi.SKIP_ACTION -> DecisionRejectLabel.SKIP_ACTION
}

internal fun OnReject.toDecisionOnRejectUi(): DecisionOnRejectUi = when (this) {
    OnReject.END_RUN -> DecisionOnRejectUi.END_RUN
    OnReject.SKIP_ACTION -> DecisionOnRejectUi.SKIP_ACTION
}

internal fun PendingDecision.toDecisionUiState(): DecisionUiState = DecisionUiState(
    decisionId = decisionId,
    taskId = taskId,
    runId = runId,
    nodeId = nodeId,
    actionDescription = actionScope,
    onReject = onReject.toDecisionOnRejectUi(),
)

internal fun DecisionUiState.resolved(outcome: DecisionResolutionUi): DecisionUiState = copy(resolution = outcome)

internal fun DecisionOutcome.toDecisionResolutionUi(onReject: DecisionOnRejectUi): DecisionResolutionUi = when (this) {
    DecisionOutcome.ALLOW -> DecisionResolutionUi.ALLOWED
    DecisionOutcome.REJECT -> when (onReject) {
        DecisionOnRejectUi.END_RUN -> DecisionResolutionUi.ENDED_RUN
        DecisionOnRejectUi.SKIP_ACTION -> DecisionResolutionUi.SKIPPED
    }
}
