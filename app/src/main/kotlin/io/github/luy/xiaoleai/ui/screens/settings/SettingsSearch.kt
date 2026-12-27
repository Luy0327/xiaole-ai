package io.github.luy.xiaoleai.ui.screens.settings

import androidx.annotation.StringRes
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory

@StringRes
internal fun settingsRowTitleRes(key: String): Int = when (key) {
    "providers" -> R.string.ui_model_provider_e8c7f5
    "default_model" -> R.string.maple_settings_default_model
    "thinking" -> R.string.ui_deep_thinking_enabled_by_default_c032d6
    "memory" -> R.string.ui_memory_b55ff5
    "system_prompt" -> R.string.maple_prompts_title
    "quick_messages" -> R.string.maple_quick_title
    "conversation_groups" -> R.string.maple_group_title
    "conversation_title" -> R.string.conversation_title_settings_title
    "auto_compaction" -> R.string.settings_auto_compaction
    "privacy_models" -> R.string.maple_privacy_models_title
    "phone" -> R.string.maple_phone_ui_title
    "maple_dive" -> R.string.maple_dive_title
    "virtual_display" -> R.string.settings_virtual_display_title
    "permissions" -> R.string.ui_permission_health_3048bb
    "background_run" -> R.string.maple_route_background_run
    "system_entry" -> R.string.maple_route_system_entry
    "tools" -> R.string.settings_tools_list
    "browser_tools" -> R.string.maple_settings_browser_tools
    "web_tools" -> R.string.web_tools_settings_title
    "image_generation" -> R.string.image_gen_settings_title
    "speech" -> R.string.speech_settings_title
    "blocked_paths" -> R.string.maple_system_blocked_title
    "scheduled_tasks" -> R.string.route_scheduled_tasks
    "subagents" -> R.string.ui_misc_route_subagents
    "skills" -> R.string.route_skills
    "mcp" -> R.string.route_mcp_servers
    "plugins" -> R.string.route_plugins
    "modules" -> R.string.route_modules
    "terminal" -> R.string.route_terminal
    "linux_environment" -> R.string.maple_settings_linux_environment
    "local_server" -> R.string.data_local_server_title
    "appearance" -> R.string.appearance_title
    "characters" -> R.string.conversation_dock_characters
    "lore_books" -> R.string.maple_lore_title
    "regex_rules" -> R.string.maple_regex_title
    "language" -> R.string.settings_language
    "github_account" -> R.string.maple_library_account_title
    "data_backup" -> R.string.maple_settings_data_management
    "conversation_share" -> R.string.data_share_route_title
    "devices" -> R.string.maple_device_route_title
    SETTINGS_ABOUT_ROW -> R.string.maple_route_about
    else -> SettingsCategoriesByKey.getValue(key).titleRes
}

internal fun settingsGroupsForQuery(query: String, text: (Int) -> String): List<SettingsRowGroup> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return SettingsHomeGroups
    fun matches(@StringRes id: Int): Boolean = text(id).contains(keyword, ignoreCase = true)
    fun matchesRow(key: String): Boolean = matches(settingsRowTitleRes(key)) || when (key) {
        "thinking" -> matches(R.string.settings_default_reasoning_effort)
        "system_prompt" -> matches(R.string.maple_settings_system_prompt)
        "skills" -> matches(R.string.maple_settings_search_skills)
        "data_backup" -> matches(R.string.data_backup_title)
        SettingsCategory.Accounts.name -> matches(R.string.maple_library_account_login) ||
            matches(settingsRowTitleRes("github_account"))
        else -> false
    }

    return buildList {
        for (group in SettingsHomeGroups) {
            val direct = mutableListOf<String>()
            val nested = mutableListOf<SettingsRowGroup>()
            for (key in group.rows) {
                val category = SettingsCategoriesByKey[key]
                if (category == null || category == SettingsCategory.Accounts) {
                    if (matchesRow(key)) direct.add(key)
                    continue
                }
                val rows = category.groups.flatMap { section ->
                    section.rows.filter(::matchesRow)
                }
                if (rows.isNotEmpty()) {
                    nested.add(SettingsRowGroup("search_$key", category.titleRes, rows))
                } else if (matches(category.titleRes) || matches(category.summaryRes)) {
                    direct.add(key)
                }
            }
            if (direct.isNotEmpty()) {
                add(SettingsRowGroup(group.key, group.titleRes, direct))
            } else if (nested.isEmpty() && group.titleRes?.let(::matches) == true) {
                add(group)
            }
            addAll(nested)
        }
    }
}
