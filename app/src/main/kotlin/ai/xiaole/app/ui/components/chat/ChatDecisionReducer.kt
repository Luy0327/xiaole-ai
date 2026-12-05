package ai.xiaole.app.ui.components.chat

import ai.xiaole.app.agent.runtime.ipc.AgentEvent
import ai.xiaole.app.ui.components.decision.DecisionResolutionUi
import ai.xiaole.app.ui.components.decision.DecisionUiState
import ai.xiaole.app.ui.components.decision.resolved
import ai.xiaole.app.ui.components.decision.toDecisionResolutionUi
import ai.xiaole.app.ui.components.decision.toDecisionUiState

/** Immutable projection of the existing Runtime Decision event stream. */
internal fun List<DecisionUiState>.applyDecisionEvent(event: AgentEvent): List<DecisionUiState> = when (event) {
    is AgentEvent.DecisionRequired -> {
        if (any { it.decisionId == event.decision.decisionId }) this
        else this + event.decision.toDecisionUiState()
    }
    is AgentEvent.DecisionResolved -> {
        val index = indexOfFirst { it.decisionId == event.resolution.decisionId }
        if (index < 0 || this[index].resolution != null) this
        else toMutableList().also { decisions ->
            val current = decisions[index]
            decisions[index] = current.resolved(
                event.resolution.outcome.toDecisionResolutionUi(current.onReject),
            )
        }
    }
    else -> this
}

/** The chat card exposes only the oldest pending Decision; resolved entries remain for context. */
internal fun List<DecisionUiState>.firstPending(): DecisionUiState? = firstOrNull { it.resolution == null }

/** Prevents rapid duplicate UI dispatch across allow/reject buttons while persistence is in flight. */
internal class DecisionActionGate {
    private val inFlight = mutableSetOf<String>()
    @Synchronized fun tryDispatch(decisionId: String): Boolean =
        decisionId.isNotBlank() && inFlight.add(decisionId)

    @Synchronized fun releaseAfterPersistenceFailure(decisionId: String) {
        inFlight.remove(decisionId)
    }
}
