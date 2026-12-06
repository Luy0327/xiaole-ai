/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionProactiveSettingsTest {
    @Test
    fun intensityPresetsMapToBudgetAndCooldown() {
        assertEquals(1, CompanionProactiveSettings.forIntensity(0).dailyBudget)
        assertEquals(8, CompanionProactiveSettings.forIntensity(0).minIntervalHours)
        assertEquals(3, CompanionProactiveSettings.forIntensity(1).dailyBudget)
        assertEquals(6, CompanionProactiveSettings.forIntensity(2).dailyBudget)
        assertEquals(2, CompanionProactiveSettings.forIntensity(2).minIntervalHours)
    }

    @Test
    fun repositoryPersistsEnabledAndIntensity() {
        val context = RuntimeEnvironment.getApplication() as Context
        val repository = CompanionProactiveSettingsRepository(
            context.getSharedPreferences("test_proactive", Context.MODE_PRIVATE),
        )
        repository.save(CompanionProactiveSettings.forIntensity(2).copy(enabled = false))

        val stored = repository.get()
        assertFalse(stored.enabled)
        assertEquals(2, stored.intensity)
        assertEquals(6, stored.dailyBudget)
    }
}
