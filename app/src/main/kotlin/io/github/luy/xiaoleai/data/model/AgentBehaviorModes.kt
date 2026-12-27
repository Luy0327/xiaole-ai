package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable
import org.json.JSONObject

/** 小乐的行为模式：助手只响应明确要求，伙伴可建议，自主可在授权范围内主动推进。 */
internal enum class AgentBehaviorMode { ASSISTANT, PARTNER, AUTONOMOUS }

internal enum class AgentTaskMode { GOAL, DEFAULT, PLAN }

internal enum class AgentResourceMode(val defaultBudget: AgentBudget) {
    ECONOMY(AgentBudget(30, 1)),
    DAILY(AgentBudget(120, 3)),
    AUTONOMOUS(AgentBudget(null, 8)),
}

@Serializable
internal data class AgentBudget(val modelRounds: Int?, val maxConcurrentSubagents: Int? = null) {
    init {
        require(modelRounds == null || modelRounds > 0)
        require(maxConcurrentSubagents == null || maxConcurrentSubagents >= 0)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("modelRounds", modelRounds ?: JSONObject.NULL)
        .put("maxConcurrentSubagents", maxConcurrentSubagents)

    companion object {
        fun parseCount(value: String, minimum: Int = 1): Int? = value.trim()
            .takeIf { text -> text.all { it in '0'..'9' } }
            ?.toIntOrNull()?.takeIf { it >= minimum }

        fun fromJson(json: JSONObject): AgentBudget? {
            if (!json.has("modelRounds")) return null
            val rounds = if (json.isNull("modelRounds")) null else parseCount(json.optString("modelRounds")) ?: return null
            val agents = if (!json.has("maxConcurrentSubagents") || json.isNull("maxConcurrentSubagents")) {
                null
            } else {
                parseCount(json.optString("maxConcurrentSubagents"), 0) ?: return null
            }
            return AgentBudget(rounds, agents)
        }
    }
}

internal data class AgentBehaviorSettings(
    val behaviorMode: AgentBehaviorMode = AgentBehaviorMode.ASSISTANT,
    val resourceMode: AgentResourceMode = AgentResourceMode.DAILY,
    val taskMode: AgentTaskMode = AgentTaskMode.DEFAULT,
    val budgets: Map<AgentResourceMode, AgentBudget> = AgentResourceMode.entries.associateWith { it.defaultBudget },
) {
    val budget: AgentBudget get() = budgets[resourceMode] ?: resourceMode.defaultBudget
}
