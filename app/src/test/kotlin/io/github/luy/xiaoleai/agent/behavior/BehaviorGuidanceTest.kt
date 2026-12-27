package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import org.junit.Assert.assertTrue
import org.junit.Test

class BehaviorGuidanceTest {
    @Test
    fun guidanceKeepsBehaviorAndTaskModesIndependent() {
        val guidance = BehaviorGuidance.build(
            AgentBehaviorSettings(
                behaviorMode = AgentBehaviorMode.PARTNER,
                resourceMode = AgentResourceMode.ECONOMY,
                taskMode = AgentTaskMode.PLAN,
            ),
        )

        assertTrue(guidance.contains("行为模式：伙伴"))
        assertTrue(guidance.contains("任务模式：规划"))
        assertTrue(guidance.contains("模型回合建议 30"))
        assertTrue(guidance.contains("同时运行子代理建议 1"))
    }

    @Test
    fun autonomousResourceModeUsesAutomaticModelRounds() {
        val guidance = BehaviorGuidance.build(
            AgentBehaviorSettings(resourceMode = AgentResourceMode.AUTONOMOUS),
        )

        assertTrue(guidance.contains("模型回合建议 自动"))
        assertTrue(guidance.contains("同时运行子代理建议 8"))
    }
}
