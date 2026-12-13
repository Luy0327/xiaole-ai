package ai.xiaole.app.ui.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextLayoutResult
import ai.xiaole.app.ui.design.LumenSegmented
import ai.xiaole.app.ui.model.DshPluginItemUi
import ai.xiaole.app.ui.model.DshPluginSource
import ai.xiaole.app.ui.screens.dsh.DshPluginSwitchRow
import ai.xiaole.app.ui.model.CompanionLifeUiState
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.CompanionCreativeProjectUi
import ai.xiaole.app.ui.model.CompanionStudioUiState
import ai.xiaole.app.ui.screens.companion.CompanionOverviewScreen
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import ai.xiaole.app.ui.model.MemoryScopeUi
import ai.xiaole.app.ui.model.StructuredFactUi
import ai.xiaole.app.ui.screens.companion.CompanionRelationshipScreen
import ai.xiaole.app.ui.screens.memory.AgentMemoryScreen
import ai.xiaole.app.ui.screens.onboarding.OnboardingOverlay
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskEditorScreen
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiContentAuditTest {
    @Test
    fun weeklyTriggerAndDaySelectionAreVisibleAndAnnouncedAtLargeText() {
        ComposeAuditHost(width = 320, height = 1000, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(reduceTransparency = true), provideGlassHost = true) {
                    ScheduledTaskEditorScreen(onSaved = {}, onBack = {})
                }
            }
            fun action(id: Int) = host.nodes().first { n -> n.config.contains(SemanticsActions.OnClick) &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == host.activity.getString(id) } }
            val weekly = R.string.scheduled_trigger_weekly
            host.clickLabel(host.activity.getString(weekly))
            host.screenshot("scheduled-weekly")
            assertTrue("weekly trigger must expose selection", action(weekly).config.getOrNull(SemanticsProperties.Selected) == true)
            host.clickLabel(host.activity.getString(R.string.scheduled_editor_trigger_time))
            host.pump(40)
            val days = host.nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Checkbox }
            org.junit.Assert.assertEquals(7, days.size)
            for (node in days) {
                assertTrue("clipped weekday ${node.boundsInWindow}", node.boundsInWindow.width >= 36f && node.boundsInWindow.height >= 36f)
            }
            val saturday = R.string.scheduled_weekday_narrow_sat
            val state = SemanticsProperties.ToggleableState
            org.junit.Assert.assertEquals(androidx.compose.ui.state.ToggleableState.Off, action(saturday).config.getOrNull(state))
            host.clickLabel(host.activity.getString(saturday))
            org.junit.Assert.assertEquals(androidx.compose.ui.state.ToggleableState.On, action(saturday).config.getOrNull(state))
            val sheet = host.screenshot("scheduled-weekly-days")
            val confirm = action(R.string.action_confirm)
            val layouts = mutableListOf<TextLayoutResult>()
            confirm.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            org.junit.Assert.assertEquals("confirmation label wraps", 1, layouts.first().lineCount)
            val inset = (days.first().boundsInWindow.top.toInt() - 100 until days.first().boundsInWindow.top.toInt())
                .map { y -> android.graphics.Color.red(sheet.getPixel(30, y)) }
            assertTrue("dialog shows the page below", inset.max() - inset.min() < 12)
            host.clickLabel(host.activity.getString(R.string.action_confirm))
            host.pump(40)
            assertTrue(action(weekly).config.getOrNull(SemanticsProperties.Selected) == true)
        }
    }

    @Test
    fun unavailablePluginStillAllowsInspectionWithoutChangingState() {
        val plugin = DshPluginItemUi("example", "Example plugin with a long name", "1.0", "Description",
            DshPluginSource.Npm("example"), false, true, false, null, emptyList(), null, null, emptyList(), updateAvailable = true)
        ComposeAuditHost(width = 320, fontScale = 1.3f).use { host ->
            var details = 0
            host.setContent {
                AgentAppTheme(AppearanceSettings(reduceTransparency = true), provideGlassHost = true) {
                    DshPluginSwitchRow(plugin, false, { error("disabled toggle") }, { details++ },
                        { error("disabled uninstall") }, { error("disabled update") })
                }
            }
            val more = host.activity.getString(R.string.action_more)
            val button = host.nodes().first { more in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() &&
                it.config.contains(SemanticsActions.OnClick) }
            assertFalse(button.config.contains(SemanticsProperties.Disabled))
            host.screenshot("dsh-unavailable-long-name")
            assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
            host.pump(40)
            val menu = host.screenshot("dsh-unavailable-menu")
            val detailsLabel = host.activity.getString(R.string.dsh_plugin_view_detail)
            val entry = host.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == detailsLabel } }
            // Sample the left inset relative to the item, clear of its moving icon.
            val x0 = entry.boundsInWindow.left.toInt() + 6
            val y0 = entry.boundsInWindow.center.y.toInt()
            val gap = (y0 - 9..y0 + 9).flatMap { y -> (x0..x0 + 5).map { x -> android.graphics.Color.red(menu.getPixel(x, y)) } }
            assertTrue("DSH menu shows underlying text", gap.max() - gap.min() < 12)
            for (id in listOf(R.string.dsh_plugin_update, R.string.dsh_plugin_uninstall)) {
                val label = host.activity.getString(id)
                val item = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
                assertTrue("$label must be unavailable", item.config.contains(SemanticsProperties.Disabled) ||
                    !item.config.contains(SemanticsActions.OnClick))
            }
            host.clickLabel(host.activity.getString(R.string.dsh_plugin_view_detail))
            org.junit.Assert.assertEquals(1, details)
        }
    }

    @Test
    fun narrowTaskSegmentsShowFullLabelsAndKeepSelectionWithBadges() {
        val labels = listOf("Needs attention", "In progress", "Schedules", "History")
        val selected = mutableStateOf(0)
        ComposeAuditHost(width = 272, height = 420, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    LumenSegmented(labels, selected.value, { selected.value = it }, badges = listOf(128, 12))
                }
            }
            for ((index, label) in labels.withIndex()) {
                val tab = host.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
                val layouts = mutableListOf<TextLayoutResult>()
                tab.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                val layout = layouts.single { it.layoutInput.text.text == label }
                val last = layout.lineCount - 1
                assertFalse("ellipsized tab $label", layout.isLineEllipsized(last))
                assertTrue("incomplete tab $label", layout.getLineEnd(last) == label.length &&
                    layout.getLineBottom(last) <= layout.size.height + 1f &&
                    layout.size.width <= tab.boundsInWindow.width && layout.size.height <= tab.boundsInWindow.height)
                for (line in 0..last) {
                    assertTrue("clipped tab $label", layout.getLineLeft(line) >= -1f &&
                        layout.getLineRight(line) <= layout.size.width + 1f)
                }
                host.clickLabel(label)
                org.junit.Assert.assertEquals(index, selected.value)
            }
            host.screenshot("task-segments-with-counts")
        }
    }

    @Test
    fun changingRoleResetsExpandedFactsAndKeepsEveryScopeReadOnly() {
        ComposeAuditHost(width = 320, height = 1000, fontScale = 1.3f).use { host ->
            val count = mutableStateOf(0)
            val name = mutableStateOf("Mira")
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    val role = MemoryScopeUi(name.value, name.value)
                    AgentMemoryScreen(AgentMemoryUiState(isLoading = false, scope = role, availableRoleScope = role,
                        structuredFactItems = (1..count.value).map { StructuredFactUi("id-$it", 1, "${name.value} fact $it", false) }), {})
                }
            }
            fun facts() = host.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }.filter { " fact " in it }
            for (n in listOf(0, 1, 8, 9)) {
                count.value = n
                host.pump()
                org.junit.Assert.assertEquals(minOf(n, 8), facts().size)
                assertFalse(host.nodes().any { it.config.contains(SemanticsActions.SetText) })
            }
            host.clickLabel(host.activity.getString(R.string.ui_show_all_items, 9))
            assertTrue(facts().any { "Mira fact 9" in it })
            name.value = "Second"
            host.pump()
            org.junit.Assert.assertEquals(8, facts().size)
            assertTrue(facts().all { "Second" in it })
            host.screenshot("role-switch-narrow")
        }
    }

    @Test
    fun sixthStudioProjectOpensAndCollapsesFromOverview() {
        ComposeAuditHost(width = 360, height = 1600).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    CompanionOverviewScreen(CompanionLifeUiState(isLoading = false), CompanionRelationshipUiState(isLoading = false),
                        CompanionPersonMemoryUiState(isLoading = false), CompanionStudioUiState(false, true,
                            (1..6).map { CompanionCreativeProjectUi("id-$it", "Project $it", "story", "draft", 0, 100, 0L) }), {}, {})
                }
            }
            fun sixth() = host.nodes().any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == "Project 6" } }
            assertFalse(sixth())
            host.clickLabel(host.activity.getString(R.string.ui_show_all_items, 6))
            assertTrue(sixth())
            host.screenshot("companion-projects-expanded")
            host.clickLabel(host.activity.getString(R.string.ui_show_fewer_items, 6))
            assertFalse(sixth())
        }
    }

    private fun ComposeAuditHost.clickLabel(label: String) {
        val action = nodes().first { node -> node.config.contains(SemanticsActions.OnClick) &&
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
        assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
        pump()
    }

    @Test
    fun ninthRoleFactCanBeRevealedWithoutAnyWriteControls() {
        ComposeAuditHost().use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    AgentMemoryScreen(state = AgentMemoryUiState(isLoading = false,
                        scope = MemoryScopeUi("role_1", "Mira"), availableRoleScope = MemoryScopeUi("role_1", "Mira"),
                        structuredFactItems = (1..9).map { StructuredFactUi("fact-$it", 1, "Role fact $it", false) }), onAction = {})
                }
            }
            val expandLabel = host.activity.getString(R.string.ui_show_all_items, 9)
            val expand = host.nodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == expandLabel } &&
                    it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            assertTrue("truncated role facts need an explicit full-view action", expand != null)
            expand!!.config[SemanticsActions.OnClick].action!!.invoke()
            host.pump()
            assertTrue(host.nodes().any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text.contains("Role fact 9") } })
            assertFalse(host.nodes().any { it.config.getOrNull(SemanticsActions.SetText) != null })
            host.screenshot("role-facts-expanded")
        }
    }

    @Test
    fun anniversaryInputsKeepUsableWidthOnNarrowLargeTextWindows() {
        ComposeAuditHost(width = 320, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    CompanionRelationshipScreen(CompanionRelationshipUiState(isLoading = false), onAction = {}, onRefresh = {})
                }
            }
            val fields = host.nodes().filter { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            assertTrue(fields.isNotEmpty())
            fields.forEach { assertTrue("input too narrow: ${it.size}", it.size.width >= 80) }
            host.screenshot("relationship-320-font130")
        }
    }

    @Test
    fun shortLargeTextOnboardingCanScrollToItsPrimaryAction() {
        ComposeAuditHost(width = 360, height = 420, fontScale = 2f).use { host ->
            var finished = 0
            host.setContent { AgentAppTheme(AppearanceSettings()) { OnboardingOverlay({}, {}, { finished++ }) } }
            for ((index, action) in listOf(R.string.onboarding_next, R.string.onboarding_later, R.string.onboarding_enter_home).withIndex()) {
                host.pump(40)
                val scroll = host.nodes(unmerged = true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                val skip = host.activity.getString(R.string.onboarding_skip)
                val skipButton = host.nodes().filter { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == skip } }
                    .minBy { it.boundsInWindow.height }
                host.screenshot("onboarding-360x420-font200-$index-start")
                assertTrue("skip ${skipButton.boundsInWindow} overlaps page $index ${scroll.boundsInWindow}",
                    skipButton.boundsInWindow.bottom <= scroll.boundsInWindow.top)
                scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 10000f)
                host.pump(40)
                val label = host.activity.getString(action)
                val button = host.nodes().first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label } }
                val bounds = button.boundsInWindow
                assertTrue("$label must be visible: $bounds", bounds.height > 0 && bounds.top >= 0f && bounds.bottom <= host.height)
                host.screenshot("onboarding-360x420-font200-$index")
                host.clickLabel(label)
            }
            org.junit.Assert.assertEquals(1, finished)
        }
    }
}
