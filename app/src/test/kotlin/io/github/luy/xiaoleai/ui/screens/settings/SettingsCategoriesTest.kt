package io.github.luy.xiaoleai.ui.screens.settings

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCategoriesTest {
    /** 当前设置入口清单；归类只能挪位置，不能少或重复。 */
    private val requiredRows = listOf(
        SettingsCategory.Accounts.name, "providers", "default_model", "thinking", "appearance", "language", "about",
        "system_prompt", "memory", "conversation_groups", "auto_compaction",
        "conversation_title", "quick_messages", "privacy_models",
        "characters", "lore_books", "regex_rules", "modules", "plugins", "skills", "mcp", "subagents",
        "scheduled_tasks", "tools", "browser_tools", "web_tools", "image_generation", "speech",
        "blocked_paths", "terminal", "linux_environment", "local_server", "phone", "maple_dive", "virtual_display",
        "system_entry", "permissions", "background_run", "data_backup", "conversation_share",
        "devices", "github_account",
    )

    private val homeKeys = SettingsHomeGroups.flatMap { it.rows }

    private fun reachableRows(): List<String> = homeKeys.flatMap { key ->
        val category = SettingsCategoriesByKey[key]
        val children = category?.groups.orEmpty().flatMap { it.rows }
        if (category == null || category == SettingsCategory.Accounts) listOf(key) + children else children
    } + SETTINGS_ABOUT_ROW

    @Test
    fun everyPreviousEntryIsReachableExactlyOnce() {
        val rows = reachableRows()
        assertEquals(rows.size, rows.toSet().size)
        assertEquals(requiredRows.toSet(), rows.toSet())
        rows.forEach { assertTrue(it, settingsRowTitleRes(it) != 0) }
    }

    @Test
    fun everyCategoryIsLinkedFromTheSettingsHomeOnce() {
        val linked = homeKeys.mapNotNull(SettingsCategoriesByKey::get)
        assertEquals(linked.size, linked.toSet().size)
        assertEquals(SettingsCategory.entries.toSet(), linked.toSet())
    }

    @Test
    fun homeGroupsKeepTheApprovedOrder() {
        assertEquals(
            listOf(
                listOf("providers", "default_model", "thinking"),
                listOf("Conversation", "PhoneSystem", "Tools", "Automation"),
                listOf("Extensions", "Runtime"),
                listOf("appearance", "Roleplay", "language"),
                listOf("Accounts", "Data", "devices"),
            ),
            SettingsHomeGroups.map { it.rows },
        )
        assertEquals(SettingsHomeGroups.size, SettingsHomeGroups.map { it.key }.toSet().size)
        assertTrue(SettingsCategory.Data.groups.none { "devices" in it.rows })
        assertTrue(SettingsCategory.Accounts.groups.any { "github_account" in it.rows })
    }

    @Test
    fun tasksAndRuntimeHaveSeparateDestinations() {
        assertEquals(listOf("scheduled_tasks", "subagents"), SettingsCategory.Automation.groups.single().rows)
        assertEquals(listOf("terminal", "linux_environment", "local_server"), SettingsCategory.Runtime.groups.single().rows)
        assertEquals(listOf("skills", "mcp", "plugins", "modules"), SettingsCategory.Extensions.groups.single().rows)
    }

    @Test
    fun pluginPlacementsRemainUniqueAcrossHomeAndCategories() {
        val placements = HomePluginGroups.toList() + SettingsCategory.entries.flatMap { it.pluginGroups }
        assertEquals(listOf("ai", "appearance", "general", "host", "phone", "plugins"), placements.sorted())
        assertEquals(placements.toSet(), AllSettingsPluginGroups)
    }

    @Test
    fun searchUsesTheSameRowKeysAndKeepsAccountAndEffortActionsTogether() {
        val labels = mapOf(
            R.string.maple_library_account_login to "Sign in to GitHub",
            R.string.settings_default_reasoning_effort to "Default effort",
            R.string.maple_settings_linux_environment to "Linux",
            R.string.route_scheduled_tasks to "Scheduled tasks",
            R.string.maple_settings_cat_automation to "Tasks and automation",
            R.string.maple_settings_group_accounts_data to "账号与数据",
            R.string.maple_settings_data_management to "数据管理",
            R.string.data_backup_title to "数据备份",
            R.string.maple_settings_search_skills to "技能",
        )
        fun search(query: String) = settingsGroupsForQuery(query) { labels[it].orEmpty() }.flatMap { it.rows }
        assertEquals(homeKeys, search("  "))
        assertEquals(listOf("Accounts"), search("github"))
        assertEquals(listOf("thinking"), search("effort"))
        assertEquals(listOf("linux_environment"), search("  LINUX "))
        assertEquals(listOf("scheduled_tasks"), search("tasks"))
        assertEquals(listOf("Automation"), search("automation"))
        assertEquals(listOf("skills"), search("技能"))
        assertEquals(listOf("data_backup"), search("数据"))
        assertEquals(listOf("data_backup"), search("备份"))
        assertTrue(search("not found").isEmpty())
    }

    @Test
    fun mapleDiveIsAlongsidePhoneControl() {
        val phoneRows = SettingsCategory.PhoneSystem.groups.single { it.key == "phone" }.rows
        assertEquals(listOf("phone", "maple_dive", "virtual_display"), phoneRows)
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
