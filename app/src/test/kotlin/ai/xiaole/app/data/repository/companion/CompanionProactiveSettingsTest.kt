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

    @Test
    fun repositoryPersistsEditedQuietHoursAndClampsInvalidHours() {
        val context = RuntimeEnvironment.getApplication() as Context
        val repository = CompanionProactiveSettingsRepository(
            context.getSharedPreferences("test_proactive_quiet_hours", Context.MODE_PRIVATE),
        )

        repository.save(repository.get().copy(quietStartHour = 22, quietEndHour = 6))
        assertEquals(22, repository.get().quietStartHour)
        assertEquals(6, repository.get().quietEndHour)

        repository.save(repository.get().copy(quietStartHour = 30, quietEndHour = -1))
        assertEquals(23, repository.get().quietStartHour)
        assertEquals(0, repository.get().quietEndHour)
    }

    @Test
    fun changingIntensityPreservesQuietHoursAndDeliveryChoices() {
        val existing = CompanionProactiveSettings(
            enabled = false,
            dailyBudget = 3,
            quietStartHour = 21,
            quietEndHour = 6,
            minIntervalHours = 4,
            inAppDelivery = false,
            voiceDelivery = true,
        )
        val updated = CompanionProactiveSettings.withIntensity(existing, 2)

        assertFalse(updated.enabled)
        assertEquals(21, updated.quietStartHour)
        assertEquals(6, updated.quietEndHour)
        assertEquals(false, updated.inAppDelivery)
        assertEquals(true, updated.voiceDelivery)
        assertEquals(6, updated.dailyBudget)
        assertEquals(2, updated.minIntervalHours)
    }

    @Test
    fun editingBudgetAloneKeepsOtherFieldsAndDerivesIntensity() {
        val existing = CompanionProactiveSettings(
            enabled = false,
            dailyBudget = 3,
            quietStartHour = 21,
            quietEndHour = 6,
            minIntervalHours = 5,
            inAppDelivery = false,
            voiceDelivery = true,
        )

        val low = CompanionProactiveSettings.withDailyBudget(existing, 1)
        assertEquals(existing.copy(dailyBudget = 1), low)
        assertEquals(0, low.intensity)

        val high = CompanionProactiveSettings.withDailyBudget(existing, 6)
        assertEquals(2, high.intensity)
        assertEquals(5, high.minIntervalHours)

        assertEquals(6, CompanionProactiveSettings.withDailyBudget(existing, 99).dailyBudget)
        assertEquals(1, CompanionProactiveSettings.withDailyBudget(existing, 0).dailyBudget)
    }

    @Test
    fun editingMinIntervalAloneKeepsOtherFieldsAndClamps() {
        val existing = CompanionProactiveSettings(
            enabled = true,
            dailyBudget = 6,
            quietStartHour = 22,
            quietEndHour = 8,
            minIntervalHours = 2,
            inAppDelivery = true,
            voiceDelivery = true,
        )

        val updated = CompanionProactiveSettings.withMinIntervalHours(existing, 12)
        assertEquals(existing.copy(minIntervalHours = 12), updated)
        assertEquals(2, updated.intensity)

        assertEquals(24, CompanionProactiveSettings.withMinIntervalHours(existing, 48).minIntervalHours)
        assertEquals(1, CompanionProactiveSettings.withMinIntervalHours(existing, 0).minIntervalHours)
    }
}
