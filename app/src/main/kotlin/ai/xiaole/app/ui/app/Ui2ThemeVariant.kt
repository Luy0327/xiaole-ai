package ai.xiaole.app.ui.app

import ai.xiaole.app.data.model.AppearanceNightComfort

/** 夜间时段（本地时间）：22:00（含）至 07:00（不含），AUTO 模式的生效窗口。 */
private val NIGHT_HOURS = (22..23) + (0..6)

/**
 * 夜间舒适档是否生效（design_draft R10 / §7 P52）：
 * 仅深色下生效；ON 常开、AUTO 仅夜间时段、OFF 关闭。
 * 纯函数（小时入参），时间来源由调用方提供，便于测试。
 */
fun resolveNightComfortActive(mode: AppearanceNightComfort, isDark: Boolean, localHour: Int): Boolean {
    if (!isDark) return false
    return when (mode) {
        AppearanceNightComfort.OFF -> false
        AppearanceNightComfort.ON -> true
        AppearanceNightComfort.AUTO -> localHour in NIGHT_HOURS
    }
}
