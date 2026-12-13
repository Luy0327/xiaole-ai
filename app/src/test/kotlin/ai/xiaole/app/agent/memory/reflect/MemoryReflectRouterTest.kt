package ai.xiaole.app.agent.memory.reflect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MemoryReflectRouterTest {
    @Test
    fun broadSynthesisQueriesAreClassifiedForExplicitReflectOnly() {
        val decision = MemoryReflectRouter.classify("比较过去几个月的休闲活动，找找规律")

        assertEquals(ReflectRoute.REFLECT, decision.route)
        assertEquals("cross_time_synthesis", decision.reasonCategory)
        assertFalse(decision.shouldExecuteReflect)
    }

    @Test
    fun directFactAndSourceQuestionsStayOnLightRecall() {
        assertEquals(ReflectRoute.LIGHT_RECALL, MemoryReflectRouter.classify("我喜欢什么饮料？").route)
        assertEquals(ReflectRoute.LIGHT_RECALL, MemoryReflectRouter.classify("这条记忆来自哪里？").route)
    }

    @Test
    fun ambiguousPromptRequestsExplicitToolWithoutAutomaticExecution() {
        val decision = MemoryReflectRouter.classify("最近怎么样？")

        assertEquals(ReflectRoute.EXPLICIT_REFLECT_REQUIRED, decision.route)
        assertFalse(decision.shouldExecuteReflect)
    }
}
