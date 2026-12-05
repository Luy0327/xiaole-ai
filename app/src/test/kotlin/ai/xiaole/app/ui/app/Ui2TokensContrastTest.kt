package ai.xiaole.app.ui.app

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * design_draft.md §9.1 六变体令牌的可访问性契约：
 * 文字/内容色 ≥ 4.5:1，识别控件必需的描边/焦点环 ≥ 3:1，均按 bg-page 与 surface-1 两层实测。
 * 对比度计算遵循 WCAG 2.x 相对亮度公式。
 */
class Ui2TokensContrastTest {

    private val variants = listOf(
        Ui2Tokens.WarmLight,
        Ui2Tokens.WarmDark,
        Ui2Tokens.WarmNight,
        Ui2Tokens.ProLight,
        Ui2Tokens.ProDark,
        Ui2Tokens.ProNight,
    )

    private fun luminance(color: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun variantName(t: Ui2ColorTokens): String =
        "${t.family}/${if (t.isDark) "dark" else "light"}${if (t.nightComfort) "/night" else ""}"

    @Test
    fun textAndContentColors_meetAaOnPageAndSurface_inAllSixVariants() {
        for (t in variants) {
            val surfaces = listOf("bgPage" to t.bgPage, "surface1" to t.surface1)
            val contents = listOf(
                "textPrimary" to t.textPrimary,
                "textSecondary" to t.textSecondary,
                "primaryContent" to t.primaryContent,
                "success" to t.success,
                "warning" to t.warning,
                "danger" to t.danger,
                "info" to t.info,
            )
            for ((surfaceName, surface) in surfaces) {
                for ((contentName, content) in contents) {
                    val ratio = contrast(content, surface)
                    assertTrue(
                        "${variantName(t)}: $contentName on $surfaceName = $ratio, expected >= 4.5",
                        ratio >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun onPrimary_meetsAaOnPrimaryFill_inAllSixVariants() {
        for (t in variants) {
            val ratio = contrast(t.onPrimary, t.primaryFill)
            assertTrue(
                "${variantName(t)}: onPrimary on primaryFill = $ratio, expected >= 4.5",
                ratio >= 4.5,
            )
        }
    }

    @Test
    fun controlOutlineAndFocusRing_meetNonTextOnSurfaces_inAllSixVariants() {
        for (t in variants) {
            for ((surfaceName, surface) in listOf("bgPage" to t.bgPage, "surface1" to t.surface1)) {
                for ((name, color) in listOf("controlOutline" to t.controlOutline, "focusRing" to t.focusRing)) {
                    val ratio = contrast(color, surface)
                    assertTrue(
                        "${variantName(t)}: $name on $surfaceName = $ratio, expected >= 3.0",
                        ratio >= 3.0,
                    )
                }
            }
        }
    }

    @Test
    fun nightVariants_onlyDarkenBackgrounds_contentColorsMatchDarkCounterpart() {
        val pairs = listOf(Ui2Tokens.WarmDark to Ui2Tokens.WarmNight, Ui2Tokens.ProDark to Ui2Tokens.ProNight)
        for ((dark, night) in pairs) {
            assertEquals(variantName(dark), dark.textPrimary, night.textPrimary)
            assertEquals(variantName(dark), dark.textSecondary, night.textSecondary)
            assertEquals(variantName(dark), dark.primaryContent, night.primaryContent)
            assertEquals(variantName(dark), dark.primaryFill, night.primaryFill)
            assertEquals(variantName(dark), dark.success, night.success)
            assertEquals(variantName(dark), dark.warning, night.warning)
            assertEquals(variantName(dark), dark.danger, night.danger)
            assertEquals(variantName(dark), dark.info, night.info)
            assertTrue("${variantName(night)}: bgPage should be darker", luminance(night.bgPage) < luminance(dark.bgPage))
            assertTrue("${variantName(night)}: surface1 should be darker", luminance(night.surface1) < luminance(dark.surface1))
        }
    }

    @Test
    fun documentedAnchorRatios_matchDesignTable() {
        // design_draft §9.1 表内实测锚点（±0.05 容差）
        assertEquals(4.97, contrast(Ui2Tokens.WarmLight.primaryContent, Ui2Tokens.WarmLight.bgPage), 0.05)
        assertEquals(5.30, contrast(Ui2Tokens.WarmLight.onPrimary, Ui2Tokens.WarmLight.primaryFill), 0.05)
        assertEquals(7.46, contrast(Ui2Tokens.WarmDark.onPrimary, Ui2Tokens.WarmDark.primaryFill), 0.05)
        assertEquals(15.44, contrast(Ui2Tokens.WarmDark.textPrimary, Ui2Tokens.WarmDark.bgPage), 0.05)
    }

    @Test
    fun stateLayers_useDocumentedAlphas() {
        // Compose sRGB 颜色按 8 位量化存储 alpha（31/255≈0.1216），故容差 0.01。
        for (t in variants) {
            assertEquals("${variantName(t)}: pressed", 0.12, t.statePressed.alpha.toDouble(), 0.01)
            assertEquals("${variantName(t)}: selected", 0.08, t.stateSelected.alpha.toDouble(), 0.01)
            assertEquals("${variantName(t)}: disabled graphic", 0.38, t.stateDisabledGraphic.alpha.toDouble(), 0.01)
            assertEquals("${variantName(t)}: error", 0.12, t.stateError.alpha.toDouble(), 0.01)
        }
    }
}
