package ai.xiaole.app.ui.app

import ai.xiaole.app.data.model.AppearanceNightComfort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T1.2：外观设置（主题族 / 夜间舒适档）到六变体令牌的解析规则（design_draft R10/§7 P52）。
 * 夜间舒适档只在深色下生效；AUTO 在夜间时段（22:00 含 至 07:00 不含）生效。
 */
class Ui2ThemeVariantResolutionTest {

    // ── Ui2Tokens.of 六变体选择（T1.1 回补测试） ──────────────────────────

    @Test
    fun of_selectsLightVariant_regardlessOfNightComfort() {
        assertEquals(Ui2Tokens.WarmLight, Ui2Tokens.of(Ui2ThemeFamily.WARM, isDark = false, nightComfort = true))
        assertEquals(Ui2Tokens.ProLight, Ui2Tokens.of(Ui2ThemeFamily.PROFESSIONAL, isDark = false, nightComfort = true))
    }

    @Test
    fun of_selectsDarkVariant_whenDarkWithoutNightComfort() {
        assertEquals(Ui2Tokens.WarmDark, Ui2Tokens.of(Ui2ThemeFamily.WARM, isDark = true, nightComfort = false))
        assertEquals(Ui2Tokens.ProDark, Ui2Tokens.of(Ui2ThemeFamily.PROFESSIONAL, isDark = true, nightComfort = false))
    }

    @Test
    fun of_selectsNightVariant_whenDarkWithNightComfort() {
        assertEquals(Ui2Tokens.WarmNight, Ui2Tokens.of(Ui2ThemeFamily.WARM, isDark = true, nightComfort = true))
        assertEquals(Ui2Tokens.ProNight, Ui2Tokens.of(Ui2ThemeFamily.PROFESSIONAL, isDark = true, nightComfort = true))
    }

    // ── 夜间舒适档解析 ───────────────────────────────────────────────────

    @Test
    fun nightComfort_off_isNeverActive() {
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.OFF, isDark = true, localHour = 23))
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.OFF, isDark = true, localHour = 12))
    }

    @Test
    fun nightComfort_on_isActiveWhenDark() {
        assertTrue(resolveNightComfortActive(AppearanceNightComfort.ON, isDark = true, localHour = 12))
    }

    @Test
    fun nightComfort_isIgnored_whenLight() {
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.ON, isDark = false, localHour = 23))
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = false, localHour = 23))
    }

    @Test
    fun nightComfort_auto_followsNightHours() {
        assertTrue(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 22))
        assertTrue(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 23))
        assertTrue(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 0))
        assertTrue(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 6))
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 7))
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 12))
        assertFalse(resolveNightComfortActive(AppearanceNightComfort.AUTO, isDark = true, localHour = 21))
    }
}
