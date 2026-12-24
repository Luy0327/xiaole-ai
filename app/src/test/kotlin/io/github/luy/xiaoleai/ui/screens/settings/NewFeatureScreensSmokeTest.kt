package io.github.luy.xiaoleai.ui.screens.settings

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.data.repository.AgentIdentityRepository
import io.github.luy.xiaoleai.data.repository.AgentPrivacySettingsRepository
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.data.repository.EvolutionLabRepository
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import io.github.luy.xiaoleai.data.repository.ProviderRepository
import io.github.luy.xiaoleai.data.repository.RequestTaskRepository
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.app.AgentAppTheme
import io.github.luy.xiaoleai.ui.app.RuntimeServiceTestHost
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory
import io.github.luy.xiaoleai.ui.screens.growth.GrowthScreen
import io.github.luy.xiaoleai.ui.screens.memory.MemoryRecordsScreen
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
class NewFeatureScreensSmokeTest {
    private fun renderScreen(name: String, content: @Composable (ComponentActivity) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val runtimeService = RuntimeServiceTestHost(activity.application)
        val looper = shadowOf(Looper.getMainLooper())
        val app = activity.application
        AgentBehaviorSettingsRepository.init(app)
        AgentIdentityRepository.init(app)
        AgentPrivacySettingsRepository.init(app)
        MemoryRecordRepository.init(app)
        EvolutionLabRepository.init(app)
        DeviceRegistryRepository.init(app)
        ExperienceRepository.init(app)
        ProviderRepository.init(app)
        WorkRepository.init(app)
        RequestTaskRepository.init(app)
        try {
            activity.setContent {
                AgentAppTheme(appearance = AppearanceSettings()) {
                    content(activity)
                }
            }
            looper.idle()
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, 1080, 2400)
            looper.idle()
        } catch (t: Throwable) {
            throw AssertionError("$name failed: ${t.stackTraceToString()}", t)
        } finally {
            controller.pause().stop().destroy()
            runtimeService.close()
        }
    }

    @Test fun identityScreenComposes() = renderScreen("IdentityScreen") { IdentityScreen(onBack = {}) }
    @Test fun memoryRecordsScreenComposes() = renderScreen("MemoryRecordsScreen") { MemoryRecordsScreen(onBack = {}) }
    @Test fun behaviorModesScreenComposes() = renderScreen("BehaviorModesScreen") { BehaviorModesScreen(onBack = {}) }
    @Test fun privacyModelsScreenComposes() = renderScreen("PrivacyModelsScreen") { PrivacyModelsScreen(onBack = {}) }
    @Test fun evolutionLabScreenComposes() = renderScreen("EvolutionLabScreen") { EvolutionLabScreen(onBack = {}) }
    @Test fun deviceScreenComposes() = renderScreen("DeviceScreen") { DeviceScreen(onBack = {}) }
    @Test fun growthScreenComposes() = renderScreen("GrowthScreen") { GrowthScreen(onBack = {}) }
    @Test fun conversationCategoryComposes() = renderScreen("SettingsCategoryScreen(Conversation)") {
        SettingsCategoryScreen(category = SettingsCategory.Conversation, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun roleplayCategoryComposes() = renderScreen("SettingsCategoryScreen(Roleplay)") {
        SettingsCategoryScreen(category = SettingsCategory.Roleplay, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun extensionsCategoryComposes() = renderScreen("SettingsCategoryScreen(Extensions)") {
        SettingsCategoryScreen(category = SettingsCategory.Extensions, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun toolsCategoryComposes() = renderScreen("SettingsCategoryScreen(Tools)") {
        SettingsCategoryScreen(category = SettingsCategory.Tools, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun phoneSystemCategoryComposes() = renderScreen("SettingsCategoryScreen(PhoneSystem)") {
        SettingsCategoryScreen(category = SettingsCategory.PhoneSystem, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun dataCategoryComposes() = renderScreen("SettingsCategoryScreen(Data)") {
        SettingsCategoryScreen(category = SettingsCategory.Data, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun settingsHomeComposes() = renderScreen("SettingsScreen") {
        SettingsScreen(context = it, onNavigate = {}, onBack = {})
    }
    @Test fun toolsScreenComposes() = renderScreen("AgentToolsScreen") {
        io.github.luy.xiaoleai.ui.screens.tools.AgentToolsScreen(
            state = io.github.luy.xiaoleai.ui.state.buildToolsState(it),
            onAction = {},
        )
    }
    @Test fun workLibraryScreenComposes() = renderScreen("WorkLibraryScreen") {
        io.github.luy.xiaoleai.ui.screens.works.WorkLibraryScreen(onBack = {}, onOpenWork = {})
    }
    @Test fun taskSpaceScreenComposes() = renderScreen("TaskSpaceScreen") {
        io.github.luy.xiaoleai.ui.screens.tasks.TaskSpaceScreen(
            conversations = emptyList(),
            onBack = {},
            onOpenConversation = {},
            onOpenRun = {},
            onOpenTaskDetail = {},
        )
    }
}
