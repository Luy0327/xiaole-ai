package ai.xiaole.app.agent.model

import ai.xiaole.app.agent.context.PersonalSearchTools
import ai.xiaole.app.agent.model.catalog.AgentPhoneToolCatalog

/** 标记原始参数或结果不得进入持久会话的工具。 */
internal object AgentSensitiveToolPolicy {
    fun isSensitive(toolName: String): Boolean {
        val canonicalName = PersonalSearchTools.canonical(toolName)
        return toolName.startsWith("mcp_") || canonicalName in sensitiveTools ||
            canonicalName in PersonalSearchTools.names || canonicalName in AgentPhoneToolCatalog.names
    }

    private val sensitiveTools = setOf(
        "get_setting",
        "wifi_credentials",
        "recent_notifications",
        "search_notification_history",
        "recent_app_activity",
        "app_usage_summary",
        "get_current_location",
        "get_device_environment",
        "list_alarms",
        "list_active_timers",
        "search_clipboard_history",
        "get_health_summary",
        "read_sms_code",
        "get_logcat",
        "search_media",
        "search_audio",
        "search_recordings",
        "search_files",
        "search_calendar_events",
        "search_contacts",
        "search_call_history",
        "search_messages",
        "search_downloads",
        "search_notes",
        "search_coloros_recordings",
        "search_recording_summaries",
        "search_system_memories",
        "search_saved_places",
        "search_personal_orders",
        "search_qq_chat_images",
        "search_wechat_chat_images",
        "read_image",
        "set_setting",
        "memory_get",
        "memory_write",
        "memory_search",
        "memory_source",
        "memory_remember",
        "memory_forget",
        "memory_reflect",
        "character_memory_get",
        "character_memory_write",
        "companion_device_context",
        "companion_screen_context",
        "companion_creative",
        "companion_together_session",
    )
}
