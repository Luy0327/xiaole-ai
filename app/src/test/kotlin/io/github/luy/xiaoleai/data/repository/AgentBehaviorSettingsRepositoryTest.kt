package io.github.luy.xiaoleai.data.repository

import io.github.luy.xiaoleai.data.model.AgentBehaviorMode
import io.github.luy.xiaoleai.data.model.AgentBehaviorSettings
import io.github.luy.xiaoleai.data.model.AgentResourceMode
import io.github.luy.xiaoleai.data.model.AgentTaskMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun oldQuotasAreDiscardedWhileModeSelectionsSurvive() {
        val settings = AgentBehaviorSettingsRepository.decode(
            JSONObject("""{"resource":"AUTONOMOUS","taskMode":"GOAL","budgets":{"AUTONOMOUS":{"modelRounds":2}}}"""),
        )
        assertEquals(AgentResourceMode.UNLIMITED, settings.resourceMode)
        assertEquals(AgentTaskMode.GOAL, settings.taskMode)
        AgentResourceMode.entries.forEach { mode ->
            val selected = settings.copy(resourceMode = mode)
            val encoded = AgentBehaviorSettingsRepository.encode(selected)
            assertFalse(encoded.has("budgets"))
            assertEquals(selected, AgentBehaviorSettingsRepository.decode(encoded))
        }
    }
}
