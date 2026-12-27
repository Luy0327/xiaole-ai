package io.github.luy.xiaoleai.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.ui.navigation.SettingsCategory

/** 分类页里的一组设置项；[titleRes] 为空时这组不显示标题。 */
internal class SettingsRowGroup(
    val key: String,
    @StringRes val titleRes: Int?,
    val rows: List<String>,
)

internal const val SETTINGS_ABOUT_ROW = "about"

internal val SettingsHomeGroups = listOf(
    SettingsRowGroup(
        key = "models",
        titleRes = R.string.maple_settings_group_models,
        rows = listOf("providers", "default_model", "thinking"),
    ),
    SettingsRowGroup(
        key = "assistant",
        titleRes = R.string.maple_settings_group_agent,
        rows = listOf(
            SettingsCategory.Conversation.name,
            SettingsCategory.PhoneSystem.name,
            SettingsCategory.Tools.name,
            SettingsCategory.Automation.name,
        ),
    ),
    SettingsRowGroup(
        key = "extensions",
        titleRes = R.string.maple_settings_group_extensions,
        rows = listOf(SettingsCategory.Extensions.name, SettingsCategory.Runtime.name),
    ),
    SettingsRowGroup(
        key = "personalization",
        titleRes = R.string.maple_settings_group_personalization,
        rows = listOf("appearance", SettingsCategory.Roleplay.name, "language"),
    ),
    SettingsRowGroup(
        key = "accounts_data",
        titleRes = R.string.maple_settings_group_accounts_data,
        rows = listOf(SettingsCategory.Accounts.name, SettingsCategory.Data.name, "devices"),
    ),
)

internal val SettingsCategoriesByKey = SettingsCategory.entries.associateBy { it.name }
internal val HomePluginGroups = setOf("ai", "appearance", "general")
internal val SettingsCategory.pluginGroups: Set<String>
    get() = when (this) {
        SettingsCategory.Extensions -> setOf("plugins")
        SettingsCategory.Tools -> setOf("host")
        SettingsCategory.PhoneSystem -> setOf("phone")
        else -> emptySet()
    }

internal val AllSettingsPluginGroups = HomePluginGroups + SettingsCategory.entries.flatMap { it.pluginGroups }

private val ConversationGroups = listOf(
    SettingsRowGroup(
        key = "context",
        titleRes = R.string.maple_settings_sub_context,
        rows = listOf("memory", "system_prompt", "quick_messages", "conversation_groups", "conversation_title", "auto_compaction"),
    ),
    SettingsRowGroup(
        key = "privacy",
        titleRes = R.string.maple_privacy_chat_title,
        rows = listOf("privacy_models"),
    ),
)

private val RoleplayGroups = listOf(
    SettingsRowGroup(
        key = "roleplay",
        titleRes = null,
        rows = listOf("characters", "lore_books", "regex_rules"),
    ),
)

private val ExtensionGroups = listOf(
    SettingsRowGroup(
        key = "extensions",
        titleRes = R.string.maple_settings_sub_extensions,
        rows = listOf("skills", "mcp", "plugins", "modules"),
    ),
)

private val AutomationGroups = listOf(
    SettingsRowGroup(
        key = "automation",
        titleRes = null,
        rows = listOf("scheduled_tasks", "subagents"),
    ),
)

private val ToolGroups = listOf(
    SettingsRowGroup(
        key = "tools",
        titleRes = R.string.maple_settings_sub_tools,
        rows = listOf("tools", "browser_tools", "web_tools", "image_generation", "speech", "blocked_paths"),
    ),
)

private val RuntimeGroups = listOf(
    SettingsRowGroup(
        key = "runtime",
        titleRes = null,
        rows = listOf("terminal", "linux_environment", "local_server"),
    ),
)

private val PhoneSystemGroups = listOf(
    SettingsRowGroup(
        key = "phone",
        titleRes = R.string.maple_settings_sub_phone,
        rows = listOf("phone", "maple_dive", "virtual_display"),
    ),
    SettingsRowGroup(
        key = "system",
        titleRes = R.string.maple_settings_sub_system,
        rows = listOf("permissions", "background_run", "system_entry"),
    ),
)

private val AccountGroups = listOf(
    SettingsRowGroup(
        key = "accounts",
        titleRes = R.string.maple_library_account_title,
        rows = listOf("github_account"),
    ),
)

private val DataGroups = listOf(
    SettingsRowGroup(
        key = "data",
        titleRes = null,
        rows = listOf("data_backup", "conversation_share"),
    ),
)

internal val SettingsCategory.groups: List<SettingsRowGroup>
    get() = when (this) {
        SettingsCategory.Conversation -> ConversationGroups
        SettingsCategory.Roleplay -> RoleplayGroups
        SettingsCategory.Extensions -> ExtensionGroups
        SettingsCategory.Automation -> AutomationGroups
        SettingsCategory.Tools -> ToolGroups
        SettingsCategory.Runtime -> RuntimeGroups
        SettingsCategory.PhoneSystem -> PhoneSystemGroups
        SettingsCategory.Accounts -> AccountGroups
        SettingsCategory.Data -> DataGroups
    }

@get:StringRes
internal val SettingsCategory.titleRes: Int
    get() = when (this) {
        SettingsCategory.Conversation -> R.string.maple_settings_cat_conversation
        SettingsCategory.Roleplay -> R.string.maple_settings_sub_roleplay
        SettingsCategory.Extensions -> R.string.maple_settings_cat_extensions
        SettingsCategory.Automation -> R.string.maple_settings_cat_automation
        SettingsCategory.Tools -> R.string.maple_settings_cat_tools
        SettingsCategory.Runtime -> R.string.maple_settings_sub_runtime
        SettingsCategory.PhoneSystem -> R.string.maple_settings_cat_phone_system
        SettingsCategory.Accounts -> R.string.maple_settings_cat_accounts
        SettingsCategory.Data -> R.string.maple_settings_cat_data
    }

@get:StringRes
internal val SettingsCategory.summaryRes: Int
    get() = when (this) {
        SettingsCategory.Conversation -> R.string.maple_settings_cat_conversation_summary
        SettingsCategory.Roleplay -> R.string.maple_settings_cat_roleplay_summary
        SettingsCategory.Extensions -> R.string.maple_settings_cat_extensions_summary
        SettingsCategory.Automation -> R.string.maple_settings_cat_automation_summary
        SettingsCategory.Tools -> R.string.maple_settings_cat_tools_summary
        SettingsCategory.Runtime -> R.string.maple_settings_cat_runtime_summary
        SettingsCategory.PhoneSystem -> R.string.maple_settings_cat_phone_system_summary
        SettingsCategory.Accounts -> R.string.maple_library_account_title
        SettingsCategory.Data -> R.string.maple_settings_cat_data_summary
    }

internal val SettingsCategory.icon: ImageVector
    get() = when (this) {
        SettingsCategory.Conversation -> Icons.Rounded.ChatBubble
        SettingsCategory.Roleplay -> Icons.Rounded.TheaterComedy
        SettingsCategory.Extensions -> Icons.Rounded.Extension
        SettingsCategory.Automation -> Icons.Rounded.Schedule
        SettingsCategory.Tools -> Icons.Rounded.Build
        SettingsCategory.Runtime -> Icons.Rounded.Terminal
        SettingsCategory.PhoneSystem -> Icons.Rounded.Smartphone
        SettingsCategory.Accounts -> Icons.Rounded.AccountCircle
        SettingsCategory.Data -> Icons.Rounded.CloudSync
    }
