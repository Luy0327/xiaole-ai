package ai.xiaole.app.agent.companion.relationships

import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionRelationship
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionRelationshipPromptTest {
    @Test
    fun profileBoundaryIsIncludedInRelationshipMemoryPrompt() {
        val prompt = CompanionRelationshipPrompt.build(
            relationship = CompanionRelationship(
                owner = MemoryOwnerKey.Assistant,
                nickname = "Mira",
                boundary = "Do not discuss medical history unless asked",
            ),
            todayAnniversaries = emptyList(),
            upcomingAnniversaries = emptyList(),
        )

        assertTrue(prompt.contains("关系边界: Do not discuss medical history unless asked"))
    }
}
