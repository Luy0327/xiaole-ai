package ai.xiaole.app.data.repository

import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.datastore.SettingsDataStore
import ai.xiaole.app.data.model.AppearanceAccentColor
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceNightComfort
import ai.xiaole.app.data.model.AppearanceThemeFamily
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.data.model.AppearanceDensity
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
class AppearanceSettingsRepositoryTest {
    @Test
    fun appearanceRoundTripPreservesExistingSettingsFields() = runBlocking {
        val before = SettingsDataStore.settings()
        val providerId = "provider-${UUID.randomUUID()}"
        val modelId = "model-${UUID.randomUUID()}"
        val appearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.DARK,
            themeFamily = AppearanceThemeFamily.PROFESSIONAL,
            nightComfort = AppearanceNightComfort.AUTO,
            density = AppearanceDensity.COMPACT,
            monetEnabled = true,
            accentColor = AppearanceAccentColor.TEAL,
        )

        try {
            SettingsDataStore.updateSettings {
                it.copy(
                    selectedProviderId = providerId,
                    selectedModelId = modelId,
                    memoryEnabled = false,
                )
            }
            AppearanceSettingsRepository.update(appearance)

            assertEquals(appearance, AppearanceSettingsRepository.settingsFlow().first())
            val after = SettingsDataStore.settings()
            assertEquals(providerId, after.selectedProviderId)
            assertEquals(modelId, after.selectedModelId)
            assertEquals(false, after.memoryEnabled)
        } finally {
            SettingsDataStore.updateSettings { before }
        }
    }

    @Test
    fun transformUpdatesDoNotOverwriteEarlierAppearanceChanges() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update { it.copy(monetEnabled = true) }
            AppearanceSettingsRepository.update { it.copy(pureBlackEnabled = true) }
            AppearanceSettingsRepository.update { it.copy(progressiveBlurEnabled = false) }

            val actual = AppearanceSettingsRepository.settings()
            assertEquals(true, actual.monetEnabled)
            assertEquals(true, actual.pureBlackEnabled)
            assertEquals(false, actual.progressiveBlurEnabled)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }

    @Test
    fun densityUpdatesArePersistedAndPreserveOtherAppearanceFields() = runBlocking {
        val before = AppearanceSettingsRepository.settings()
        try {
            AppearanceSettingsRepository.update {
                it.copy(themeFamily = AppearanceThemeFamily.PROFESSIONAL, density = AppearanceDensity.COMPACT)
            }

            val actual = AppearanceSettingsRepository.settings()
            assertEquals(AppearanceDensity.COMPACT, actual.density)
            assertEquals(AppearanceThemeFamily.PROFESSIONAL, actual.themeFamily)
        } finally {
            AppearanceSettingsRepository.update(before)
        }
    }
}
