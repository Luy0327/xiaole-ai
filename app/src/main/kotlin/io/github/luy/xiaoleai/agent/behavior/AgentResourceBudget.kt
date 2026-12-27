package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBudget
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository

/**
 * 资源模式的软预算：给模型调度使用，不是正常运行的硬停止条件。
 */
internal object AgentResourceBudget {
    fun budget(mode: AgentResourceMode): AgentBudget =
        AgentBehaviorSettingsRepository.state.value.budgets[mode] ?: mode.defaultBudget

    fun current(override: AgentBudget? = null): AgentBudget =
        override ?: budget(AgentBehaviorSettingsRepository.state.value.resourceMode)
}
