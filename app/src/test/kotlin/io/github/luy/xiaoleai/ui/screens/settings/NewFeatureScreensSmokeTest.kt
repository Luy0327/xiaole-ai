package io.github.luy.xiaoleai.ui.screens.settings

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.core.view.allViews
import io.github.luy.xiaoleai.BuildConfig
import io.github.luy.xiaoleai.EtaApp
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.data.library.GitHubAccountState
import io.github.luy.xiaoleai.data.model.AppearanceSettings
import io.github.luy.xiaoleai.data.model.MemoryKind
import io.github.luy.xiaoleai.data.model.MemoryOrigin
import io.github.luy.xiaoleai.data.model.MemoryRecord
import io.github.luy.xiaoleai.data.model.MemoryRecordStatus
import io.github.luy.xiaoleai.data.repository.AgentBehaviorSettingsRepository
import io.github.luy.xiaoleai.data.repository.AgentPrivacySettingsRepository
import io.github.luy.xiaoleai.data.repository.DeviceRegistryRepository
import io.github.luy.xiaoleai.data.repository.ExperienceRepository
import io.github.luy.xiaoleai.data.repository.MemoryRecordRepository
import io.github.luy.xiaoleai.data.repository.ProviderRepository
import io.github.luy.xiaoleai.data.repository.RequestTaskRepository
import io.github.luy.xiaoleai.data.repository.WorkRepository
import io.github.luy.xiaoleai.ui.app.AgentAppTheme
import io.github.luy.xiaoleai.ui.app.RuntimeServiceTestHost
import io.github.luy.xiaoleai.ui.model.AgentMemoryAction
import io.github.luy.xiaoleai.ui.model.AgentMemoryUiState
import io.github.luy.xiaoleai.ui.navigation.AppRoute
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory
import io.github.luy.xiaoleai.ui.screens.growth.GrowthScreen
import io.github.luy.xiaoleai.ui.screens.library.GitHubAccountPreference
import io.github.luy.xiaoleai.ui.screens.memory.AgentMemoryScreen
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private fun ComponentActivity.rows() =
        window.decorView.allViews.filterIsInstance<ViewRootForTest>().first()
            .semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)

    private fun ComponentActivity.rowWithText(title: String) = rows().single { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title }
    }

    private fun ComponentActivity.layoutScreen() {
        val decor = window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, 1080, 2400)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.settle() {
        repeat(8) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(80))
            layoutScreen()
            window.decorView.allViews.filterIsInstance<ViewRootForTest>().first().measureAndLayoutForTest()
        }
    }

    private fun ComponentActivity.search(value: String): List<String> {
        val input = rows().single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(input.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))
        settle()
        return rows().flatMap { row ->
            row.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        }
    }

    private fun renderScreen(
        name: String,
        verify: (ComponentActivity) -> Unit = {},
        content: @Composable (ComponentActivity) -> Unit,
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val runtimeService = RuntimeServiceTestHost(activity.application)
        val looper = shadowOf(Looper.getMainLooper())
        val app = activity.application
        AgentBehaviorSettingsRepository.init(app)
        AgentPrivacySettingsRepository.init(app)
        MemoryRecordRepository.init(app)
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
            activity.layoutScreen()
            verify(activity)
        } catch (t: Throwable) {
            throw AssertionError("$name failed: ${t.stackTraceToString()}", t)
        } finally {
            controller.pause().stop().destroy()
            runtimeService.close()
        }
    }

    @Test
    fun memorySearchIncludesDraftConditionsAndForgottenEntriesWithoutChangingTheDraft() {
        val active = MemoryRecord(
            id = "active", kind = MemoryKind.FACT, text = "Prefer dark mode", conditions = "At night",
            origin = MemoryOrigin.USER_STATED, sourceConversationId = null, sourceTaskId = null,
            status = MemoryRecordStatus.ACTIVE, revision = 1, createdAtMs = 1L, updatedAtMs = 1L,
        )
        val forgotten = active.copy(
            id = "forgotten", text = "Use light mode", conditions = "", status = MemoryRecordStatus.FORGOTTEN,
        )
        val state = AgentMemoryUiState(isLoading = false, savedContent = "Saved", draft = "Quiet at night")
        val actions = mutableListOf<AgentMemoryAction>()
        renderScreen("AgentMemoryScreen", verify = { activity ->
            activity.rowWithText(activity.getString(R.string.maple_memory_document))
            activity.rowWithText(active.text)
            activity.rowWithText(forgotten.text)
            val combined = activity.search(" NIGHT ")
            assertTrue(combined.toString(), state.draft in combined && active.text in combined)
            assertFalse(combined.toString(), forgotten.text in combined)
            val inactive = activity.search("light")
            assertTrue(inactive.toString(), forgotten.text in inactive)
            assertTrue(activity.getString(R.string.maple_memory_records_section_forgotten) in inactive)
            assertFalse(active.text in inactive || state.draft in inactive)
            assertTrue(activity.getString(R.string.maple_memory_records_search_empty_title) in activity.search("no-match"))
            assertTrue(active.text in activity.search(""))
            activity.search("night")
            assertTrue(activity.rowWithText(state.draft).config[SemanticsActions.OnClick].action!!.invoke())
            activity.settle()
            val editor = activity.rows().single { it.config.getOrNull(SemanticsProperties.EditableText)?.text == state.draft }
            assertEquals(TextRange(9, 14), editor.config[SemanticsProperties.TextSelectionRange])
            activity.rowWithText(forgotten.text)
            assertTrue(actions.isEmpty())
        }) {
            AgentMemoryScreen(state = state, records = listOf(active, forgotten), onAction = { actions.add(it) })
        }
    }

    @Test
    fun memoryReadFailureOffersRetryInsteadOfAnEmptyEditor() {
        var action: AgentMemoryAction? = null
        renderScreen("MemoryReadFailure", verify = { activity ->
            activity.rowWithText("Read failed")
            val retry = activity.rowWithText(activity.getString(R.string.maple_action_retry))
            assertTrue(retry.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(AgentMemoryAction.Retry, action)
        }) {
            AgentMemoryScreen(state = AgentMemoryUiState(isLoading = false, loadError = "Read failed"), onAction = { action = it })
        }
    }

    @Test
    fun groupMemoryOnlyShowsItsOwnEditor() {
        renderScreen("GroupMemory", verify = { activity ->
            activity.rowWithText(activity.getString(R.string.maple_memory_document))
            assertEquals(1, activity.rows().count { it.config.contains(SemanticsActions.SetText) })
            assertFalse(activity.rows().any { it.config.contains(SemanticsProperties.ToggleableState) })
        }) {
            AgentMemoryScreen(state = AgentMemoryUiState(isLoading = false), header = {}, onAction = {})
        }
    }

    @Test fun privacyModelsScreenComposes() = renderScreen("PrivacyModelsScreen") { PrivacyModelsScreen(onBack = {}) }
    @Test fun deviceScreenComposes() = renderScreen("DeviceScreen", verify = { activity ->
        activity.rowWithText(activity.getString(R.string.maple_device_pair_scan))
        activity.rowWithText(activity.getString(R.string.maple_device_pair_invite_button))
        assertFalse(activity.rows().any { it.config.contains(SemanticsActions.SetText) })
    }) { DeviceScreen(onBack = {}) }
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
    @Test fun automationCategoryOpensTasks() {
        var destination: AppRoute? = null
        renderScreen("SettingsCategoryScreen(Automation)", verify = { activity ->
            activity.rowWithText(activity.getString(R.string.ui_misc_route_subagents))
            val tasks = activity.rowWithText(activity.getString(R.string.route_scheduled_tasks))
            assertTrue(tasks.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(AppRoute.ScheduledTasks, destination)
        }) {
            SettingsCategoryScreen(SettingsCategory.Automation, it, onNavigate = { route -> destination = route }, onBack = {})
        }
    }
    @Test fun runtimeCategoryOpensLinuxEnvironment() {
        var destination: AppRoute? = null
        renderScreen("SettingsCategoryScreen(Runtime)", verify = { activity ->
            activity.rowWithText(activity.getString(R.string.route_terminal))
            activity.rowWithText(activity.getString(R.string.data_local_server_title))
            val linux = activity.rowWithText(activity.getString(R.string.maple_settings_linux_environment))
            assertTrue(linux.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(AppRoute.LinuxEnvironment, destination)
        }) {
            SettingsCategoryScreen(SettingsCategory.Runtime, it, onNavigate = { route -> destination = route }, onBack = {})
        }
    }
    @Test fun phoneSystemCategoryComposes() = renderScreen("SettingsCategoryScreen(PhoneSystem)") {
        SettingsCategoryScreen(category = SettingsCategory.PhoneSystem, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun accountsCategoryComposes() = renderScreen("SettingsCategoryScreen(Accounts)", verify = { activity ->
        val expected = if (BuildConfig.GITHUB_CLIENT_ID.isBlank()) {
            R.string.maple_library_account_not_configured
        } else {
            R.string.maple_library_account_connect
        }
        activity.rowWithText(activity.getString(expected))
    }) {
        SettingsCategoryScreen(category = SettingsCategory.Accounts, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun connectedGitHubEntryShowsTheAccountAndOpensManagement() {
        var opened = false
        renderScreen("GitHubAccountPreference", verify = { activity ->
            val row = activity.rowWithText(activity.getString(R.string.maple_library_account_title))
            val labels = row.config[SemanticsProperties.Text].map { it.text }
            assertTrue("test-user" in labels)
            assertTrue(activity.getString(R.string.maple_library_account_signed_in) in labels)
            assertTrue(row.config[SemanticsActions.OnClick].action!!.invoke())
            assertTrue(opened)
        }) {
            GitHubAccountPreference(GitHubAccountState.SignedIn("test-user")) { opened = true }
        }
    }
    @Test fun dataCategoryComposes() = renderScreen("SettingsCategoryScreen(Data)", verify = { activity ->
        val devices = activity.getString(R.string.maple_device_route_title)
        assertFalse(activity.rows().any { row -> row.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == devices } })
    }) {
        SettingsCategoryScreen(category = SettingsCategory.Data, context = it, onNavigate = {}, onBack = {})
    }
    @Test fun settingsSearchOpensAccountsAndNestedEntriesAndClears() {
        var destination: AppRoute? = null
        renderScreen("SettingsScreen", verify = { activity ->
            fun open(query: String, title: Int, expected: AppRoute) {
                val results = activity.search(query)
                assertTrue(results.toString(), activity.getString(title) in results)
                val row = activity.rowWithText(activity.getString(title))
                assertTrue(row.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(expected, destination)
            }
            val provider = activity.getString(R.string.ui_model_provider_e8c7f5)
            activity.rowWithText(provider)
            open("github", R.string.maple_settings_cat_accounts, AppRoute.SettingsCategoryPage(SettingsCategory.Accounts))
            open("  linux ", R.string.maple_settings_linux_environment, AppRoute.LinuxEnvironment)
            open(activity.getString(R.string.data_backup_title), R.string.maple_settings_data_management, AppRoute.DataBackup)
            open(activity.getString(R.string.route_scheduled_tasks), R.string.route_scheduled_tasks, AppRoute.ScheduledTasks)
            open(activity.getString(R.string.maple_route_about), R.string.maple_route_about, AppRoute.About)
            assertTrue(activity.getString(R.string.maple_settings_search_empty) in activity.search("no-match-12345"))
            assertTrue(provider in activity.search(""))
        }) { activity ->
            SettingsScreen(context = activity, onNavigate = { destination = it }, onBack = {})
        }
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
}
