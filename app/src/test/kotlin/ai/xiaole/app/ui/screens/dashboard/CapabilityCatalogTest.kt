package ai.xiaole.app.ui.screens.dashboard

import ai.xiaole.app.ui.model.ToolGroupUi
import ai.xiaole.app.ui.model.ToolItemUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityCatalogTest {
    private val groups = listOf(
        ToolGroupUi("web", "Web", listOf(ToolItemUi("web_search", "Search", "Find pages"))),
        ToolGroupUi("terminal", "Root terminal", listOf(ToolItemUi("terminal", "Shell", "Run commands"))),
        ToolGroupUi(
            "personal_data",
            "Photos and files",
            listOf(ToolItemUi("search_media", "Search media", "Find photos")),
        ),
    )

    @Test
    fun searchMatchesGoalsAndGroupsCommonBeforeAdvanced() {
        val cards = buildCapabilityCards(groups) { true }

        assertEquals(listOf("personal_data"), filterCapabilities(cards, query = "整理照片").map { it.id })
        assertEquals(listOf("web"), filterCapabilities(cards, query = "find pages").map { it.id })
        assertEquals(listOf("web", "personal_data", "terminal"), groupCapabilities(cards).flatMap { it.cards }.map { it.id })
        assertTrue(filterCapabilities(cards, query = "nothing matches").isEmpty())
    }

    @Test
    fun enabledAndDiscoverableSectionsUseRealGrantProjection() {
        val cards = buildCapabilityCards(groups) { it == "web_search" }

        assertEquals(listOf("web"), filterCapabilities(cards, CapabilitySection.ENABLED).map { it.id })
        assertEquals(
            listOf("terminal", "personal_data"),
            filterCapabilities(cards, CapabilitySection.DISCOVERABLE).map { it.id },
        )
        assertFalse(cards.first { it.id == "terminal" }.enabled)
        assertTrue(cards.first { it.id == "web" }.enabled)
    }

    @Test
    fun advancedDefaultsDisableOnlyAdvancedToolsAndNeverOverwriteExistingChoices() {
        val cards = buildCapabilityCards(groups) { true }
        val grants = FakeCapabilityGrantStore(hasAssignments = false)

        applyAdvancedCapabilityDefaults(cards, grants)
        assertEquals(setOf("terminal"), grants.disabled)
        assertEquals(emptySet<String>(), grants.enabled)

        val existing = FakeCapabilityGrantStore(hasAssignments = true)
        applyAdvancedCapabilityDefaults(cards, existing)
        assertTrue(existing.disabled.isEmpty())
    }

    private class FakeCapabilityGrantStore(
        private val hasAssignments: Boolean,
    ) : CapabilityGrantStore {
        val disabled = mutableSetOf<String>()
        val enabled = mutableSetOf<String>()

        override fun hasExplicitAssignments(): Boolean = hasAssignments

        override fun isEnabled(toolId: String): Boolean = toolId !in disabled

        override fun setEnabled(toolIds: Collection<String>, enabled: Boolean) {
            toolIds.forEach { id ->
                if (enabled) {
                    this.enabled += id
                    disabled -= id
                } else {
                    disabled += id
                    this.enabled -= id
                }
            }
        }
    }
}
