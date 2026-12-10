package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryRecallRoutingTest {
    @Test
    fun routesGoalAndCurrentStateQuestionsToProjectLayers() {
        assertEquals(
            MemoryQueryIntent.GOAL,
            MemoryRecallRouter.route("这个创作项目的目标和计划是什么").intent,
        )
        assertEquals(
            MemoryQueryIntent.CURRENT_STATE,
            MemoryRecallRouter.route("当前项目进度和下一步是什么").intent,
        )
        assertEquals(MemoryLayer.GOAL, MemoryLayer.from("experience", "creative_project_created"))
    }

    @Test
    fun routesRelationshipAndExperienceQuestionsToEvidenceLayers() {
        val relationship = MemoryRecallRouter.route("我和小明的关系与边界")
        val experience = MemoryRecallRouter.route("我们上次一起做过什么")

        assertEquals(MemoryQueryIntent.RELATIONSHIP, relationship.intent)
        assertEquals(MemoryLayer.RELATIONSHIP, relationship.orderedLayers.first())
        assertEquals(MemoryQueryIntent.EXPERIENCE, experience.intent)
        assertEquals(MemoryLayer.EXPERIENCE, experience.orderedLayers.first())
        assertEquals(MemoryLayer.RELATIONSHIP, MemoryLayer.from("experience", "relationship_change"))
    }

    @Test
    fun explicitIntentOverridesOnlyTheRouteNotTheQuery() {
        val route = MemoryRecallRouter.route("我喜欢什么", MemoryQueryIntent.SKILL)

        assertEquals(MemoryQueryIntent.SKILL, route.intent)
        assertEquals(MemoryLayer.SKILL, route.orderedLayers.first())
    }
}
