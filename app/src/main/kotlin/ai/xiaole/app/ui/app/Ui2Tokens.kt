package ai.xiaole.app.ui.app

import androidx.compose.ui.graphics.Color

/**
 * UI 2.0 设计令牌（design_draft §9.1 六变体全表）。
 *
 * 颜色分三类：**填充色 fill**（primary-fill）、**内容色 content**（文字/小图标/描边）、
 * **on-color**（压在填充色上的文字）。组件只引用令牌，不写字面值。
 * brand 与 accentWarm 仅装饰（生命体形象/光晕/渐变），禁止用于任何文字。
 */
internal enum class Ui2ThemeFamily { WARM, PROFESSIONAL }

internal data class Ui2ColorTokens(
    val family: Ui2ThemeFamily,
    val isDark: Boolean,
    /** 夜间舒适档：只降 bg-page 与 surface-1 亮度，功能色与文字色不变（R10）。 */
    val nightComfort: Boolean,
    val bgPage: Color,
    val surface1: Color,
    val primaryContent: Color,
    val primaryFill: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    /** 仅装饰（生命体形象/光晕/大图形），禁作文字。 */
    val brand: Color,
    /** 仅装饰（光晕渐变）；仅温暖族有值。 */
    val accentWarm: Color?,
    /** 装饰分隔，非识别必需。 */
    val borderSubtle: Color,
    val scrim: Color,
) {
    /** 控件描边（识别必需，非文本 ≥3:1），与 primary-content 同源。 */
    val controlOutline: Color get() = primaryContent

    /** 焦点环（识别必需，非文本 ≥3:1），与 primary-content 同源。 */
    val focusRing: Color get() = primaryContent

    /** state-pressed：content 色 12%。 */
    val statePressed: Color get() = primaryContent.copy(alpha = 0.12f)

    /** state-selected：content 色 8%。 */
    val stateSelected: Color get() = primaryContent.copy(alpha = 0.08f)

    /** state-disabled：38%，仅装饰性禁用图形；禁用标签用不透明 text-secondary（R25）。 */
    val stateDisabledGraphic: Color get() = primaryContent.copy(alpha = 0.38f)

    /** state-error：danger 12%。 */
    val stateError: Color get() = danger.copy(alpha = 0.12f)
}

/**
 * 六变体 = 温暖/专业 × 浅/深/夜间。夜间是深色的子变体（R10：只降背景与面亮度）。
 * 每个令牌的实际对比度由 `Ui2TokensContrastTest` 钉住，新增/修改令牌必须重跑同一测试。
 */
internal object Ui2Tokens {

    val WarmLight = Ui2ColorTokens(
        family = Ui2ThemeFamily.WARM,
        isDark = false,
        nightComfort = false,
        bgPage = Color(0xFFFAF7F4),
        surface1 = Color(0xFFFFFFFF),
        primaryContent = Color(0xFFB44A2E),
        primaryFill = Color(0xFFB44A2E),
        onPrimary = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF292524),
        textSecondary = Color(0xFF6E6560),
        success = Color(0xFF3F6B47),
        warning = Color(0xFF8A5A12),
        danger = Color(0xFFA03A32),
        info = Color(0xFF3A5A75),
        brand = Color(0xFFE8765A),
        accentWarm = Color(0xFFF5C9A8),
        borderSubtle = Color(0xFF1C1917).copy(alpha = 0.08f),
        scrim = Color(0xFF1C1917).copy(alpha = 0.40f),
    )

    val WarmDark = Ui2ColorTokens(
        family = Ui2ThemeFamily.WARM,
        isDark = true,
        nightComfort = false,
        bgPage = Color(0xFF1C1917),
        surface1 = Color(0xFF252120),
        primaryContent = Color(0xFFF09077),
        primaryFill = Color(0xFFF09077),
        onPrimary = Color(0xFF1C1917),
        textPrimary = Color(0xFFF5F0EB),
        textSecondary = Color(0xFFA8A29E),
        success = Color(0xFF7FA88A),
        warning = Color(0xFFD4A852),
        danger = Color(0xFFE07868),
        info = Color(0xFF8AA5BF),
        brand = Color(0xFFF09077),
        accentWarm = Color(0xFFF5C9A8),
        borderSubtle = Color(0xFFF5F0EB).copy(alpha = 0.12f),
        scrim = Color.Black.copy(alpha = 0.60f),
    )

    val WarmNight = WarmDark.copy(
        nightComfort = true,
        bgPage = Color(0xFF141210),
        surface1 = Color(0xFF171413),
        onPrimary = Color(0xFF141210),
    )

    val ProLight = Ui2ColorTokens(
        family = Ui2ThemeFamily.PROFESSIONAL,
        isDark = false,
        nightComfort = false,
        bgPage = Color(0xFFF5F6F7),
        surface1 = Color(0xFFFFFFFF),
        primaryContent = Color(0xFF356B6A),
        primaryFill = Color(0xFF356B6A),
        onPrimary = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF292524),
        textSecondary = Color(0xFF6E6560),
        success = Color(0xFF3F6B47),
        warning = Color(0xFF8A5A12),
        danger = Color(0xFFA03A32),
        info = Color(0xFF3A5A75),
        brand = Color(0xFF356B6A),
        accentWarm = null,
        borderSubtle = Color(0xFF16181B).copy(alpha = 0.08f),
        scrim = Color(0xFF16181B).copy(alpha = 0.40f),
    )

    val ProDark = Ui2ColorTokens(
        family = Ui2ThemeFamily.PROFESSIONAL,
        isDark = true,
        nightComfort = false,
        bgPage = Color(0xFF16181B),
        surface1 = Color(0xFF1E2226),
        primaryContent = Color(0xFF6BA8A6),
        primaryFill = Color(0xFF6BA8A6),
        onPrimary = Color(0xFF16181B),
        textPrimary = Color(0xFFF5F0EB),
        textSecondary = Color(0xFFA8A29E),
        success = Color(0xFF7FA88A),
        warning = Color(0xFFD4A852),
        danger = Color(0xFFE07868),
        info = Color(0xFF8AA5BF),
        brand = Color(0xFF6BA8A6),
        accentWarm = null,
        borderSubtle = Color(0xFFF5F0EB).copy(alpha = 0.12f),
        scrim = Color.Black.copy(alpha = 0.60f),
    )

    val ProNight = ProDark.copy(
        nightComfort = true,
        bgPage = Color(0xFF101214),
        surface1 = Color(0xFF14181B),
        onPrimary = Color(0xFF101214),
    )

    /** 选择变体：夜间舒适档仅在深色下生效（R10）。 */
    fun of(family: Ui2ThemeFamily, isDark: Boolean, nightComfort: Boolean = false): Ui2ColorTokens = when {
        family == Ui2ThemeFamily.WARM && !isDark -> WarmLight
        family == Ui2ThemeFamily.WARM && nightComfort -> WarmNight
        family == Ui2ThemeFamily.WARM -> WarmDark
        family == Ui2ThemeFamily.PROFESSIONAL && !isDark -> ProLight
        family == Ui2ThemeFamily.PROFESSIONAL && nightComfort -> ProNight
        else -> ProDark
    }
}
