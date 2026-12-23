package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository

/**
 * 资源模式的执行预算：不只是提示词约束，而是运行时的实际上限。
 * 模型回合数按一次运行里的模型请求计（含工具调用后的后续回合与目标续跑）。
 */
internal object AgentResourceBudget {
    fun maxModelRounds(mode: AgentResourceMode): Int = when (mode) {
        AgentResourceMode.ECONOMY -> 30
        AgentResourceMode.DAILY -> 120
        AgentResourceMode.AUTONOMOUS -> 240
    }

    fun maxModelRounds(): Int = maxModelRounds(AgentBehaviorSettingsRepository.state.value.resourceMode)
}
