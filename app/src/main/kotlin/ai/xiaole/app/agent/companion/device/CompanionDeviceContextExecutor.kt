package ai.xiaole.app.agent.companion.device

import ai.xiaole.app.agent.model.provider.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * Read-only projection of already-authorized device facts for one explicit foreground request.
 * The owner must enforce the current-turn explicit-intent and foreground-only requirements.
 */
internal class CompanionDeviceContextExecutor(
    private val access: DeviceContextAccess,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class Capability(val wireName: String, val promptName: String) {
        LOCATION("location", "地点"),
        CALENDAR("calendar", "日历"),
        NOTIFICATIONS("notifications", "通知"),
        APP_USAGE("app_usage", "应用使用情况"),
        HEALTH("health", "健康摘要"),
        DEVICE_STATE("device_state", "设备状态"),
    }

    /** Set only by the caller after validating the active user turn and foreground app state. */
    data class InvocationEvidence(
        val explicitUserRequest: Boolean,
        val appForeground: Boolean,
        val verifiedAtMillis: Long,
        /** Exact host-classified categories requested in the user's current message. */
        val allowedCapabilities: Set<Capability> = emptySet(),
    )

    /** Evidence is call-scoped, returned by the app's current-run permission/access verifier. */
    data class AccessEvidence(
        val capability: Capability,
        val granted: Boolean,
        val verifiedAtMillis: Long,
    )

    /** A fixed, sanitized summary only; adapters must not put raw notification/message/body text here. */
    data class DeviceFact(
        val label: String,
        val value: String,
    )

    interface DeviceContextAccess {
        /** Resolve current authorization state. null/throw/ungranted means do not call read(). */
        fun authorization(capability: Capability): AccessEvidence?

        /** Read a bounded, pre-sanitized summary using existing read-only device sources. */
        suspend fun read(capability: Capability): List<DeviceFact>
    }

    suspend fun execute(
        argumentsJson: String,
        invocation: InvocationEvidence,
    ): AgentModelClient.ToolResult {
        val invocationNow = clock()
        if (!invocation.explicitUserRequest || !invocation.appForeground ||
            invocation.verifiedAtMillis <= 0L || invocation.verifiedAtMillis > invocationNow ||
            invocationNow - invocation.verifiedAtMillis > MAX_EVIDENCE_AGE_MS
        ) {
            return failure("EXPLICIT_FOREGROUND_REQUEST_REQUIRED", "仅能在用户本轮明确请求且应用当前位于前台时读取设备上下文")
        }
        if (argumentsJson.length > MAX_ARGUMENT_CHARS) {
            return failure("INVALID_ARGUMENTS", "设备上下文参数过长")
        }
        val args = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: return failure("INVALID_ARGUMENTS", "设备上下文参数无效")
        val categoriesJson = args.optJSONArray("categories")
            ?: return failure("CATEGORIES_REQUIRED", "必须指定本轮明确请求的上下文类别")
        if (args.length() != 1 || categoriesJson.length() !in 1..Capability.entries.size) {
            return failure("CATEGORIES_INVALID", "上下文类别无效")
        }
        val requested = LinkedHashSet<Capability>()
        for (index in 0 until categoriesJson.length()) {
            val wireName = categoriesJson.optString(index).trim()
            val capability = Capability.entries.firstOrNull { it.wireName == wireName }
                ?: return failure("CATEGORY_UNSUPPORTED", "包含不支持的上下文类别")
            if (capability !in invocation.allowedCapabilities) {
                return failure("CATEGORY_NOT_EXPLICITLY_REQUESTED", "只能读取用户本轮明确要求的类别")
            }
            if (!requested.add(capability)) return failure("CATEGORY_DUPLICATE", "上下文类别不能重复")
        }

        val now = clock()
        val sections = JSONArray()
        val withheld = JSONArray()
        for (capability in requested) {
            val evidence = runCatching { access.authorization(capability) }.getOrNull()
            // Fail closed: evidence must be explicit, for the exact capability, granted, and fresh.
            if (evidence == null || evidence.capability != capability || !evidence.granted ||
                evidence.verifiedAtMillis <= 0L || evidence.verifiedAtMillis > now ||
                now - evidence.verifiedAtMillis > MAX_EVIDENCE_AGE_MS
            ) {
                withheld.put(capability.wireName)
                continue
            }
            val facts = runCatching { access.read(capability) }.getOrElse { emptyList() }
                .asSequence()
                .take(MAX_FACTS_PER_CATEGORY)
                .mapNotNull { fact -> sanitizeFact(capability, fact) }
                .toList()
            if (facts.isEmpty()) {
                withheld.put(capability.wireName)
                continue
            }
            val rows = JSONArray()
            facts.forEach { fact -> rows.put(JSONObject().put("label", fact.label).put("value", fact.value)) }
            sections.put(JSONObject().put("category", capability.wireName).put("facts", rows))
        }
        val result = JSONObject()
            .put("ok", true)
            .put("scope", "explicit_foreground_read_only")
            .put("sections", sections)
            .put("unavailable_or_unverified", withheld)
            .put("notice", "仅包含本轮明确请求、且在读取前经授权验证的精简摘要；未列出的类别未读取。")
        return AgentModelClient.ToolResult(content = result.toString(), sensitive = true)
    }

    private fun sanitizeFact(capability: Capability, fact: DeviceFact): DeviceFact? {
        if (CONTROL_CHARACTERS.containsMatchIn(fact.label) || CONTROL_CHARACTERS.containsMatchIn(fact.value)) return null
        val label = oneLine(fact.label, MAX_LABEL_CHARS)
        val value = oneLine(fact.value, MAX_VALUE_CHARS)
        if (label.isBlank() || value.isBlank() || label !in SAFE_LABELS.getValue(capability)) return null
        // Label allowlists plus value validation ensure personal-content strings never pass through.
        if (!validValue(capability, label, value)) return null
        return DeviceFact(label, value)
    }

    private fun validValue(capability: Capability, label: String, value: String): Boolean = when (label) {
        "area" -> capability == Capability.LOCATION && value.length <= 80 &&
            value.matches(Regex("[\\p{L}\\p{N} .·_-]{1,80}"))
        "age_minutes" -> value.toIntOrNull()?.let { it in 0..1440 } == true
        "accuracy_bucket" -> value in setOf("high", "medium", "low", "unknown")
        "today_event_count", "recent_count", "unread_count", "steps", "exercise_minutes", "usage_minutes" ->
            value.toLongOrNull()?.let { it in 0..1_000_000 } == true
        "next_event_time" -> value.matches(Regex("(?:今天|明天)? ?(?:[01]?\\d|2[0-3]):[0-5]\\d"))
        "next_event_duration_minutes" -> value.toIntOrNull()?.let { it in 0..1440 } == true
        "active_category" -> value in setOf("communication", "work", "media", "navigation", "game", "other", "unknown")
        "sleep_hours" -> value.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..24.0 } == true
        "heart_rate_range" -> value.matches(Regex("(?:低于|约 )?\\d{1,3}(?:[-–至]\\d{1,3})? ?bpm"))
        "battery_percent" -> value.toIntOrNull()?.let { it in 0..100 } == true
        "charging", "dnd_enabled" -> value in setOf("是", "否", "未知")
        "ringer_mode", "network_type" -> value in setOf("normal", "silent", "vibrate", "wifi", "cellular", "offline", "unknown")
        else -> false
    }

    private fun oneLine(value: String, limit: Int): String =
        value.replace(Regex("[\\u0000-\\u001f\\u007f]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(limit)

    private fun failure(code: String, message: String): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(
            content = JSONObject().put("ok", false).put("code", code).put("message", message).toString(),
            sensitive = true,
        )

    companion object {
        private const val MAX_FACTS_PER_CATEGORY = 8
        private const val MAX_ARGUMENT_CHARS = 2_048
        private const val MAX_LABEL_CHARS = 48
        private const val MAX_VALUE_CHARS = 180
        private const val MAX_EVIDENCE_AGE_MS = 5_000L
        private val CONTROL_CHARACTERS = Regex("[\\u0000-\\u001f\\u007f]")

        private val SAFE_LABELS = mapOf(
            Capability.LOCATION to emptySet(),
            Capability.CALENDAR to setOf("today_event_count", "next_event_time", "next_event_duration_minutes"),
            Capability.NOTIFICATIONS to setOf("recent_count", "unread_count"),
            Capability.APP_USAGE to setOf("active_category", "usage_minutes"),
            Capability.HEALTH to setOf("steps", "sleep_hours", "exercise_minutes", "heart_rate_range"),
            Capability.DEVICE_STATE to setOf("battery_percent", "charging", "ringer_mode", "dnd_enabled", "network_type"),
        )
    }
}
