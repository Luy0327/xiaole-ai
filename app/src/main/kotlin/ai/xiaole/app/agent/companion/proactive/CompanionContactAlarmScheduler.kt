/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.repository.companion.CompanionProactiveSettingsRepository

/**
 * 主动联系的轻量周期检查。
 *
 * 不建立第二套任务系统：只注册一个下一次检查的 Alarm，触发后由接收器尝试一次
 * 带闸门的主动联系，再重新排期。设置的冷却小时数就是检查间隔，睡眠/免打扰/
 * 每日预算仍由 [CompanionProactiveEngine] 统一拦截。
 */
internal object CompanionContactAlarmScheduler {
    const val ACTION_CHECK = "ai.xiaole.app.action.COMPANION_CONTACT_CHECK"
    private const val REQUEST_CODE = 20402
    private const val MIN_FUTURITY_MS = 60_000L

    fun sync(context: Context, nowMs: Long = System.currentTimeMillis()) {
        if (Build.FINGERPRINT == "robolectric") return
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildPendingIntent(appContext)
        val settings = CompanionProactiveSettingsRepository.get(appContext).get()
        if (!settings.enabled) {
            runCatching { alarmManager.cancel(pending) }
            return
        }
        val triggerAt = nextCheckAt(nowMs, settings.minIntervalHours)
        val canExact = runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        } catch (security: SecurityException) {
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
            AndroidAgentLogger.warn("Companion contact exact alarm denied: type=${security.safeLogType()}")
        } catch (failure: RuntimeException) {
            AndroidAgentLogger.warn("Companion contact alarm failed: type=${failure.safeLogType()}")
        }
    }

    internal fun nextCheckAt(nowMs: Long, intervalHours: Int): Long {
        val interval = intervalHours.coerceIn(1, 24) * 60L * 60_000L
        return maxOf(nowMs + interval, nowMs + MIN_FUTURITY_MS)
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, CompanionContactAlarmReceiver::class.java).apply {
            action = ACTION_CHECK
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
