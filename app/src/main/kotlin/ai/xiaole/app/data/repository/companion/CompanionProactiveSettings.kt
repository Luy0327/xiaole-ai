/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.companion

import android.content.Context

internal data class CompanionProactiveSettings(
    val enabled: Boolean = true,
    val dailyBudget: Int = 3,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val minIntervalHours: Int = 4,
    val inAppDelivery: Boolean = true,
    val voiceDelivery: Boolean = false,
) {
    val intensity: Int get() = when {
        dailyBudget <= 1 -> 0
        dailyBudget >= 6 -> 2
        else -> 1
    }

    companion object {
        fun forIntensity(intensity: Int): CompanionProactiveSettings = when (intensity) {
            0 -> CompanionProactiveSettings(dailyBudget = 1, minIntervalHours = 8)
            2 -> CompanionProactiveSettings(dailyBudget = 6, minIntervalHours = 2)
            else -> CompanionProactiveSettings()
        }

        fun withIntensity(current: CompanionProactiveSettings, intensity: Int): CompanionProactiveSettings =
            forIntensity(intensity).copy(
                enabled = current.enabled,
                quietStartHour = current.quietStartHour,
                quietEndHour = current.quietEndHour,
                inAppDelivery = current.inAppDelivery,
                voiceDelivery = current.voiceDelivery,
            )

        /** 单独调每日预算：只改预算（夹到 1..6），其余字段保留；强度由预算反推。 */
        fun withDailyBudget(current: CompanionProactiveSettings, budget: Int): CompanionProactiveSettings =
            current.copy(dailyBudget = budget.coerceIn(1, 6))

        /** 单独调最小间隔：只改间隔（夹到 1..24 小时），其余字段保留。 */
        fun withMinIntervalHours(current: CompanionProactiveSettings, hours: Int): CompanionProactiveSettings =
            current.copy(minIntervalHours = hours.coerceIn(1, 24))
    }
}

internal class CompanionProactiveSettingsRepository(
    private val prefs: android.content.SharedPreferences,
) {
    fun get(): CompanionProactiveSettings = CompanionProactiveSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, true),
        dailyBudget = prefs.getInt(KEY_BUDGET, 3).coerceIn(1, 6),
        quietStartHour = prefs.getInt(KEY_QUIET_START, 23).coerceIn(0, 23),
        quietEndHour = prefs.getInt(KEY_QUIET_END, 7).coerceIn(0, 23),
        minIntervalHours = prefs.getInt(KEY_MIN_INTERVAL_HOURS, 4).coerceIn(1, 24),
        inAppDelivery = prefs.getBoolean(KEY_IN_APP, true),
        voiceDelivery = prefs.getBoolean(KEY_VOICE, false),
    )

    fun save(settings: CompanionProactiveSettings) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putInt(KEY_BUDGET, settings.dailyBudget.coerceIn(1, 6))
            .putInt(KEY_QUIET_START, settings.quietStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END, settings.quietEndHour.coerceIn(0, 23))
            .putInt(KEY_MIN_INTERVAL_HOURS, settings.minIntervalHours.coerceIn(1, 24))
            .putBoolean(KEY_IN_APP, settings.inAppDelivery)
            .putBoolean(KEY_VOICE, settings.voiceDelivery)
            .apply()
    }

    companion object {
        private const val PREFS = "companion_proactive_settings"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BUDGET = "daily_budget"
        private const val KEY_QUIET_START = "quiet_start_hour"
        private const val KEY_QUIET_END = "quiet_end_hour"
        private const val KEY_MIN_INTERVAL_HOURS = "min_interval_hours"
        private const val KEY_IN_APP = "in_app_delivery"
        private const val KEY_VOICE = "voice_delivery"

        fun get(context: Context): CompanionProactiveSettingsRepository =
            CompanionProactiveSettingsRepository(
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
            )
    }
}
