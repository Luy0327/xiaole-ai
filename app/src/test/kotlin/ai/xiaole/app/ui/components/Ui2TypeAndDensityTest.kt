package ai.xiaole.app.ui.components

import androidx.compose.ui.text.font.FontWeight
import ai.xiaole.app.ui.app.Ui2DensityTable
import ai.xiaole.app.ui.app.Ui2Radius
import ai.xiaole.app.ui.app.Ui2Spacing
import ai.xiaole.app.data.model.AppearanceDensity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * design_draft §9.2/§9.3：5 级字体 + 等宽、三级圆角、8dp 间距网格、密度一槽一值。
 * 数值逐项钉住设计稿表，改动必须同步本测试。
 */
class Ui2TypeAndDensityTest {

    private fun assertType(name: String, style: androidx.compose.ui.text.TextStyle, sp: Float, multiplier: Float, weight: FontWeight) {
        assertEquals("$name fontSize", sp, style.fontSize.value, 0.01f)
        assertEquals("$name weight", weight, style.fontWeight)
        assertEquals("$name lineHeight multiplier", multiplier, style.lineHeight.value / style.fontSize.value, 0.01f)
    }

    @Test
    fun typeScale_matchesDesignTable() {
        assertType("T1", Ui2TypeScale.T1, 28f, 1.4f, FontWeight.Medium)
        assertType("T2", Ui2TypeScale.T2, 20f, 1.5f, FontWeight.Medium)
        assertType("T3", Ui2TypeScale.T3, 16f, 1.6f, FontWeight.Normal)
        assertType("T4", Ui2TypeScale.T4, 14f, 1.5f, FontWeight.Normal)
        assertType("T5", Ui2TypeScale.T5, 12f, 1.4f, FontWeight.Medium)
        assertType("Mono", Ui2TypeScale.Mono, 14f, 1.4f, FontWeight.Normal)
    }

    @Test
    fun mono_usesBundledMonospaceFamily() {
        assertEquals(XiaoleMonospace, Ui2TypeScale.Mono.fontFamily)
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
