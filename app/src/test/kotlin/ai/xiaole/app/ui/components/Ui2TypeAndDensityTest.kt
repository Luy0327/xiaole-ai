package ai.xiaole.app.ui.components

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import ai.xiaole.app.ui.app.Ui2DensityTable
import ai.xiaole.app.ui.app.Ui2Radius
import ai.xiaole.app.ui.app.Ui2Spacing
import ai.xiaole.app.data.model.AppearanceDensity
import ai.xiaole.app.ui.design.LumenType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Lumen §5.1 typography and retained Ui2 layout metrics: verify the active type ramp and density values.
 * 更新令牌时同步调整此测试。
 */
class Ui2TypeAndDensityTest {

    private fun assertType(name: String, style: androidx.compose.ui.text.TextStyle, sp: Float, multiplier: Float, weight: FontWeight) {
        assertEquals("$name fontSize", sp, style.fontSize.value, 0.01f)
        assertEquals("$name weight", weight, style.fontWeight)
        assertEquals("$name lineHeight multiplier", multiplier, style.lineHeight.value / style.fontSize.value, 0.01f)
    }

    @Test
    fun typeScale_matchesLumenDesignTable() {
        assertType("Hero", LumenType.Hero, 40f, 1.15f, FontWeight.W700)
        assertType("LargeTitle", LumenType.LargeTitle, 30f, 1.2f, FontWeight.W700)
        assertType("Title1", LumenType.Title1, 22f, 28f / 22f, FontWeight.W600)
        assertType("Title2", LumenType.Title2, 17f, 22f / 17f, FontWeight.W600)
        assertType("Body1", LumenType.Body1, 16f, 26f / 16f, FontWeight.W400)
        assertType("Callout", LumenType.Callout, 15f, 1.4f, FontWeight.W400)
        assertType("Subhead", LumenType.Subhead, 14f, 19f / 14f, FontWeight.W400)
        assertType("Footnote", LumenType.Footnote, 13f, 17f / 13f, FontWeight.W400)
        assertType("Caption", LumenType.Caption, 11f, 14f / 11f, FontWeight.W500)
        assertType("Mono", LumenType.Mono, 13f, 20f / 13f, FontWeight.W400)
    }

    @Test
    fun mono_usesPlatformMonospaceFamily() {
        assertEquals(FontFamily.Monospace, LumenType.Mono.fontFamily)
    }

    @Test
    fun radius_isThreeLevels() {
        assertEquals(8f, Ui2Radius.Small.value, 0.01f)
        assertEquals(16f, Ui2Radius.Medium.value, 0.01f)
        assertEquals(24f, Ui2Radius.Large.value, 0.01f)
    }

    @Test
    fun spacing_onlyAllowsGridValues() {
        val values = listOf(Ui2Spacing.Xs, Ui2Spacing.Sm, Ui2Spacing.Md, Ui2Spacing.Lg, Ui2Spacing.Xl).map { it.value }
        assertEquals(listOf(8f, 16f, 24f, 32f, 48f), values)
    }

    @Test
    fun densityTable_isOneValuePerSlot() {
        val compact = Ui2DensityTable.of(AppearanceDensity.COMPACT)
        assertEquals(16f, compact.cardPadding.value, 0.01f)
        assertEquals(8f, compact.cardGap.value, 0.01f)
        assertEquals(16f, compact.pageMargin.value, 0.01f)
        assertEquals(24f, compact.groupGap.value, 0.01f)
        assertEquals(48f, compact.listRowMinHeight.value, 0.01f)
        assertEquals(720f, compact.maxPageContentWidth.value, 0.01f)

        val comfortable = Ui2DensityTable.of(AppearanceDensity.COMFORTABLE)
        assertEquals(16f, comfortable.cardPadding.value, 0.01f)
        assertEquals(16f, comfortable.cardGap.value, 0.01f)
        assertEquals(24f, comfortable.pageMargin.value, 0.01f)
        assertEquals(32f, comfortable.groupGap.value, 0.01f)
        assertEquals(56f, comfortable.listRowMinHeight.value, 0.01f)
        assertEquals(800f, comfortable.maxPageContentWidth.value, 0.01f)
    }

    @Test
    fun densitySlots_stayOnEightDpGrid() {
        for (density in AppearanceDensity.entries) {
            val t = Ui2DensityTable.of(density)
            for ((slot, v) in listOf(
                "cardPadding" to t.cardPadding,
                "cardGap" to t.cardGap,
                "pageMargin" to t.pageMargin,
                "groupGap" to t.groupGap,
                "listRowMinHeight" to t.listRowMinHeight,
            )) {
                assertEquals("${density.name}/$slot", 0f, v.value % 8f, 0.01f)
            }
        }
    }
}
