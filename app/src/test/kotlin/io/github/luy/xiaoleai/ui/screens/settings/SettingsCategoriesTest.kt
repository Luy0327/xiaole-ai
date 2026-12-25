package io.github.luy.xiaoleai.ui.screens.settings

import io.github.luy.xiaoleai.ui.navigation.SettingsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCategoriesTest {
    /** 当前设置入口清单；归类只能挪位置，不能少或重复。 */
    private val requiredRows = listOf(
        "providers", "default_model", "thinking", "appearance", "language", "about",
        "system_prompt", "identity", "memory", "memory_records", "conversation_groups", "auto_compaction",
        "conversation_title", "quick_messages", "behavior_modes", "privacy_models", "evolution_lab",
        "characters", "lore_books", "regex_rules", "modules", "plugins", "skills", "mcp", "subagents",
        "scheduled_tasks", "tools", "browser_tools", "web_tools", "image_generation", "speech",
        "blocked_paths", "terminal", "linux_environment", "local_server", "phone", "virtual_display",
        "system_entry", "permissions", "background_run", "data_backup", "conversation_share",
        "devices",
    )

    private fun reachableRows(): List<String> =
        SettingsHomeRows +
            SettingsAppRows +
            SETTINGS_ABOUT_ROW +
            SettingsCategory.entries.flatMap { category -> category.groups.flatMap { it.rows } }

    @Test
    fun everyPreviousEntryIsReachableExactlyOnce() {
        val rows = reachableRows()
        assertEquals(rows.size, rows.toSet().size)
        assertEquals(requiredRows.toSet(), rows.toSet())
    }

    @Test
    fun everyCategoryIsLinkedFromTheSettingsHomeOnce() {
        val linked = SettingsAgentCategories + SettingsAppCategories
        assertEquals(linked.size, linked.toSet().size)
        assertEquals(SettingsCategory.entries.toSet(), linked.toSet())
    }

    @Test
    fun categoryGroupsAreNonEmptyAndKeyedUniquely() {
        SettingsCategory.entries.forEach { category ->
            val groups = category.groups
            assertTrue(category.name, groups.isNotEmpty())
            assertTrue(category.name, groups.all { it.rows.isNotEmpty() })
            assertEquals(category.name, groups.size, groups.map { it.key }.toSet().size)
        }
    }
}
