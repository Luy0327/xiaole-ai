package io.github.luy.xiaoleai.data.model

/** 小乐的行为模式：助手只响应明确要求，伙伴可建议，自主可在授权范围内主动推进。 */
internal enum class AgentBehaviorMode { ASSISTANT, PARTNER, AUTONOMOUS }

/** 小乐的资源模式：决定多步推进、子代理与后台操作的积极程度。 */
internal enum class AgentResourceMode { ECONOMY, DAILY, AUTONOMOUS }

internal data class AgentBehaviorSettings(
    val behaviorMode: AgentBehaviorMode = AgentBehaviorMode.ASSISTANT,
    val resourceMode: AgentResourceMode = AgentResourceMode.DAILY,
)
