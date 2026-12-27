package io.github.luy.xiaoleai.data.repository

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentBudget
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.json.JSONObject

class AgentBehaviorSettingsRepositoryTest {
    @Test
    fun taskModesRoundTripThroughPersistentJson() {
        AgentTaskMode.entries.forEach { mode ->
            val settings = AgentBehaviorSettings(taskMode = mode)

            assertEquals(mode, AgentBehaviorSettingsRepository.decode(
                AgentBehaviorSettingsRepository.encode(settings),
            ).taskMode)
        }
    }

    @Test
    fun legacySettingsDefaultToDefaultTaskMode() {
        val settings = AgentBehaviorSettingsRepository.decode(
            JSONObject().put("behavior", AgentBehaviorMode.PARTNER.name).put("resource", AgentResourceMode.ECONOMY.name),
        )

        assertEquals(AgentBehaviorMode.PARTNER, settings.behaviorMode)
        assertEquals(AgentResourceMode.ECONOMY, settings.resourceMode)
        assertEquals(AgentTaskMode.DEFAULT, settings.taskMode)
    }

    @Test
    fun nullableBudgetFieldsRemainNullable() {
        val settings = AgentBehaviorSettings(
            budgets = AgentResourceMode.entries.associateWith { AgentBudget(null, null) },
        )

        val decoded = AgentBehaviorSettingsRepository.decode(AgentBehaviorSettingsRepository.encode(settings))

        assertEquals(settings.budgets, decoded.budgets)
    }
}
