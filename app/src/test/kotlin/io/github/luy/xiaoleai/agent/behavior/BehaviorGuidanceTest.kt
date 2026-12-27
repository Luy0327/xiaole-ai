package io.github.luy.xiaoleai.agent.behavior

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import org.junit.Assert.assertFalse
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
        assertTrue(guidance.contains("执行方式：规则"))
        assertTrue(guidance.contains("先用任务列表"))
        assertTrue(guidance.contains("资源模式：节能"))
    }

    @Test
    fun allResourceModesDelegateSchedulingWithoutQuotasOrExtraPermissions() {
        val modes = mapOf(
            AgentResourceMode.ECONOMY to "节能",
            AgentResourceMode.DAILY to "日常",
            AgentResourceMode.UNLIMITED to "无限",
        )
        modes.forEach { (mode, label) ->
            val guidance = BehaviorGuidance.build(AgentBehaviorSettings(resourceMode = mode))
            assertTrue(guidance.contains("资源模式：$label"))
            assertTrue(guidance.contains("自行安排模型回合和子代理并发"))
            assertTrue(guidance.contains("先确认"))
            assertFalse(guidance.contains("预算"))
            assertFalse(guidance.any(Char::isDigit))
        }
    }
}
