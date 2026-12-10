package ai.xiaole.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AppearanceSettings(
    val themeMode: AppearanceThemeMode = AppearanceThemeMode.SYSTEM,
    val themeFamily: AppearanceThemeFamily = AppearanceThemeFamily.WARM,
    val nightComfort: AppearanceNightComfort = AppearanceNightComfort.OFF,
    val density: AppearanceDensity = AppearanceDensity.COMFORTABLE,
    val monetEnabled: Boolean = false,
    val paletteStyle: AppearancePaletteStyle = AppearancePaletteStyle.TONAL_SPOT,
    val accentColor: AppearanceAccentColor = AppearanceAccentColor.SYSTEM,
    val pureBlackEnabled: Boolean = false,
    val progressiveBlurEnabled: Boolean = true,
    val swipeDismissEnabled: Boolean = true,
    val predictiveBackEnabled: Boolean = true,
    /** 降低透明度：G0–G3 玻璃换为不透明底（视觉规格 §14.1）。 */
    val reduceTransparency: Boolean = false,
    /** 动效档：完整 / 简化 / 关闭（§14.1）。 */
    val motionLevel: AppearanceMotionLevel = AppearanceMotionLevel.FULL,
    /** 陀螺仪驱动光源（§3），省电模式下自动关闭。 */
    val tiltLightEnabled: Boolean = true,
)

@Serializable
enum class AppearanceDensity(val persistedValue: String) {
    COMPACT("compact"),
    COMFORTABLE("comfortable");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceDensity =
            entries.firstOrNull { it.persistedValue == value } ?: COMFORTABLE
    }
}

@Serializable
enum class AppearanceThemeFamily(val persistedValue: String) {
    WARM("warm"),
    PROFESSIONAL("professional");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceThemeFamily =
            entries.firstOrNull { it.persistedValue == value } ?: WARM
    }
}

/** 夜间舒适档（design_draft §7 P52）：仅深色下生效，只降背景与面亮度。 */
@Serializable
enum class AppearanceNightComfort(val persistedValue: String) {
    OFF("off"),
    ON("on"),
    AUTO("auto");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceNightComfort =
            entries.firstOrNull { it.persistedValue == value } ?: OFF
    }
}

@Serializable
enum class AppearanceThemeMode(val persistedValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceThemeMode =
            entries.firstOrNull { it.persistedValue == value } ?: SYSTEM
    }
}

@Serializable
enum class AppearancePaletteStyle(val persistedValue: String) {
    TONAL_SPOT("tonal_spot"),
    NEUTRAL("neutral"),
    VIBRANT("vibrant"),
    EXPRESSIVE("expressive"),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    CMF("cmf");

    companion object {
        fun fromPersistedValue(value: String?): AppearancePaletteStyle =
            entries.firstOrNull { it.persistedValue == value } ?: TONAL_SPOT
    }
}

@Serializable
enum class AppearanceAccentColor(val persistedValue: String) {
    SYSTEM("system"),
    BLUE("blue"),
    PURPLE("purple"),
    PINK("pink"),
    RED("red"),
    ORANGE("orange"),
    YELLOW("yellow"),
    GREEN("green"),
    TEAL("teal");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceAccentColor =
            entries.firstOrNull { it.persistedValue == value } ?: SYSTEM
    }
}

@Serializable
enum class AppearanceMotionLevel(val persistedValue: String) {
    FULL("full"),
    REDUCED("reduced"),
    OFF("off");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceMotionLevel =
            entries.firstOrNull { it.persistedValue == value } ?: FULL
    }
}
