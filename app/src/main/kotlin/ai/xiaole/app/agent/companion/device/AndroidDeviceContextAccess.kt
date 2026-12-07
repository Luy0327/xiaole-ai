package ai.xiaole.app.agent.companion.device

import android.app.AppOpsManager
import android.os.BatteryManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Process
import android.provider.CalendarContract
import android.service.notification.StatusBarNotification
import ai.xiaole.app.agent.device.AgentNotificationHistoryService
import ai.xiaole.app.agent.device.BoundedRootCommandExecutor
import ai.xiaole.app.agent.device.CalendarPermissions
import ai.xiaole.app.agent.device.RootAccess
import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.tool.personal.AgentPersonalContextTools
import ai.xiaole.app.agent.tool.personal.AgentPrivateDatabaseTools
import ai.xiaole.app.agent.rootworker.RootCommandGatewayAdapter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject

/** Current authorization is checked for each capability before every bounded, read-only projection. */
internal class AndroidDeviceContextAccess(private val context: Context) :
    CompanionDeviceContextExecutor.DeviceContextAccess {
    private val app = context.applicationContext

    override fun authorization(
        capability: CompanionDeviceContextExecutor.Capability,
    ): CompanionDeviceContextExecutor.AccessEvidence? {
        val granted = when (capability) {
            // No approved reverse-geocoding adapter is connected; do not expose coordinates as a fake area.
            CompanionDeviceContextExecutor.Capability.LOCATION -> false
            CompanionDeviceContextExecutor.Capability.CALENDAR -> CalendarPermissions.granted(app, write = false)
            CompanionDeviceContextExecutor.Capability.NOTIFICATIONS -> AgentNotificationHistoryService.isEnabled(app)
            CompanionDeviceContextExecutor.Capability.APP_USAGE -> AgentPersonalContextTools.hasUsageAccess(app)
            CompanionDeviceContextExecutor.Capability.HEALTH -> RootAccess.isGranted
            CompanionDeviceContextExecutor.Capability.DEVICE_STATE -> true
        }
        return CompanionDeviceContextExecutor.AccessEvidence(
            capability = capability,
            granted = granted,
            verifiedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun read(
        capability: CompanionDeviceContextExecutor.Capability,
    ): List<CompanionDeviceContextExecutor.DeviceFact> = runCatching {
        when (capability) {
            CompanionDeviceContextExecutor.Capability.LOCATION -> emptyList()
            CompanionDeviceContextExecutor.Capability.CALENDAR -> readCalendar()
            CompanionDeviceContextExecutor.Capability.NOTIFICATIONS -> readNotifications()
            CompanionDeviceContextExecutor.Capability.APP_USAGE -> readUsage()
            CompanionDeviceContextExecutor.Capability.HEALTH -> readHealth()
            CompanionDeviceContextExecutor.Capability.DEVICE_STATE -> readDeviceState()
        }
    }.getOrDefault(emptyList())

    private fun readCalendar(): List<CompanionDeviceContextExecutor.DeviceFact> {
        if (!CalendarPermissions.granted(app, write = false)) return emptyList()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val instances = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(start.toString()).appendPath(end.toString()).build()
        val cursor = app.contentResolver.query(
            instances,
            arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END),
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        ) ?: return emptyList()
        var count = 0
        var truncated = false
        var next: Long? = null
        var nextDuration: Long? = null
        cursor.use {
            val beginColumn = it.getColumnIndex(CalendarContract.Instances.BEGIN)
            val endColumn = it.getColumnIndex(CalendarContract.Instances.END)
            if (beginColumn < 0 || endColumn < 0) return emptyList()
            while (it.moveToNext()) {
                if (count >= MAX_CALENDAR_EVENTS) {
                    truncated = true
                    break
                }
                count++
                val begin = it.getLong(beginColumn)
                val finish = it.getLong(endColumn)
                if (begin >= now && next == null) {
                    next = begin
                    nextDuration = ((finish - begin).coerceAtLeast(0L) / 60_000L)
                }
            }
        }
        val facts = mutableListOf<CompanionDeviceContextExecutor.DeviceFact>()
        if (!truncated) facts += CompanionDeviceContextExecutor.DeviceFact("today_event_count", count.toString())
        next?.let { timestamp ->
            val local = Instant.ofEpochMilli(timestamp).atZone(zone)
            facts += CompanionDeviceContextExecutor.DeviceFact("next_event_time", local.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))
            facts += CompanionDeviceContextExecutor.DeviceFact("next_event_duration_minutes", nextDuration.orZero().toString())
        }
        return facts
    }

    private fun readNotifications(): List<CompanionDeviceContextExecutor.DeviceFact> {
        if (!AgentNotificationHistoryService.isEnabled(app)) return emptyList()
        val active: Array<StatusBarNotification> = AgentNotificationHistoryService.currentNotifications() ?: return emptyList()
        return listOf(CompanionDeviceContextExecutor.DeviceFact("recent_count", active.size.toString()))
    }

    private fun readUsage(): List<CompanionDeviceContextExecutor.DeviceFact> {
        if (!AgentPersonalContextTools.hasUsageAccess(app)) return emptyList()
        val manager = app.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val end = System.currentTimeMillis()
        val stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - USAGE_WINDOW_MS, end).orEmpty()
        val groups = stats.asSequence().filter { it.totalTimeInForeground > 0L }
            .groupBy { usageCategory(it.packageName) }
            .mapValues { (_, values) -> values.sumOf { it.totalTimeInForeground } }
        val totalMinutes = groups.values.sum() / 60_000L
        if (groups.isEmpty()) return emptyList()
        val topCategory = groups.maxByOrNull { it.value }?.key ?: "unknown"
        return listOf(
            CompanionDeviceContextExecutor.DeviceFact("active_category", topCategory),
            CompanionDeviceContextExecutor.DeviceFact("usage_minutes", totalMinutes.coerceAtMost(1_000_000L).toString()),
        )
    }

    private fun readHealth(): List<CompanionDeviceContextExecutor.DeviceFact> {
        if (!RootAccess.isGranted) return emptyList()
        val result = AgentPrivateDatabaseTools(app, RootCommandGatewayAdapter())
            .execute("get_health_summary", JSONObject().put("days", 1)) ?: return emptyList()
        val payload = runCatching { JSONObject(result.content) }.getOrNull()?.takeIf { it.optBoolean("ok") }
            ?: return emptyList()
        val summary = payload.optJSONObject("summary") ?: return emptyList()
        val facts = mutableListOf<CompanionDeviceContextExecutor.DeviceFact>()
        summary.optJSONObject("steps")?.let { facts += CompanionDeviceContextExecutor.DeviceFact("steps", it.optLong("count").coerceIn(0L, 1_000_000L).toString()) }
        summary.optJSONObject("exercise")?.let { facts += CompanionDeviceContextExecutor.DeviceFact("exercise_minutes", (it.optLong("duration_ms").coerceAtLeast(0L) / 60_000L).coerceAtMost(1_000_000L).toString()) }
        summary.optJSONObject("sleep")?.let { facts += CompanionDeviceContextExecutor.DeviceFact("sleep_hours", "%.1f".format(java.util.Locale.ROOT, (it.optLong("duration_ms").coerceAtLeast(0L) / 3_600_000.0).coerceIn(0.0, 24.0))) }
        summary.optJSONObject("heart_rate")?.let { heart ->
            val low = heart.optLong("min_bpm").coerceIn(0L, 300L)
            val high = heart.optLong("max_bpm").coerceIn(low, 300L)
            facts += CompanionDeviceContextExecutor.DeviceFact("heart_rate_range", "$low-$high bpm")
        }
        return facts
    }

    private fun readDeviceState(): List<CompanionDeviceContextExecutor.DeviceFact> {
        val battery = app.getSystemService(BatteryManager::class.java) ?: return emptyList()
        val facts = mutableListOf(
            CompanionDeviceContextExecutor.DeviceFact("battery_percent", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100).toString()),
            CompanionDeviceContextExecutor.DeviceFact("charging", if (battery.isCharging) "是" else "否"),
        )
        // Notification-policy access is separate from notification-listener access; do not infer DND without it.
        if (app.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true) {
            val filter = app.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
            if (filter != null && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                facts += CompanionDeviceContextExecutor.DeviceFact(
                    "dnd_enabled",
                    if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) "否" else "是",
                )
            }
        }
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val network = connectivity?.activeNetwork?.let(connectivity::getNetworkCapabilities)
        val networkType = when {
            network == null -> "offline"
            network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "unknown"
        }
        facts += CompanionDeviceContextExecutor.DeviceFact("network_type", networkType)
        return facts
    }

    private fun usageCategory(packageName: String): String {
        val value = packageName.lowercase()
        return when {
            listOf("maps", "navigation", "amap").any(value::contains) -> "navigation"
            listOf("camera", "gallery", "photos", "video", "music", "player", "youtube", "bilibili").any(value::contains) -> "media"
            listOf("game", "games", "tencent.tmgp", "mihoyo", "hoyoverse").any(value::contains) -> "game"
            listOf("mail", "calendar", "docs", "office", "notion", "slack", "zoom").any(value::contains) -> "work"
            listOf("wechat", "weixin", "qq", "telegram", "whatsapp", "messaging", "sms").any(value::contains) -> "communication"
            else -> "other"
        }
    }

    private fun Long?.orZero(): Long = this ?: 0L

    private companion object {
        const val MAX_CALENDAR_EVENTS = 128
        const val USAGE_WINDOW_MS = 24L * 60L * 60L * 1000L
    }
}
