package ai.xiaole.app.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class LumenAccessibilityTest {
    @Test
    fun statusTextRemainsReadableOnItsTintedFeedbackSurface() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            val decorative = colors.status
            val content = colors.statusContent
            for ((foreground, tint) in listOf(content.done to decorative.done,
                content.waiting to decorative.waiting, content.error to decorative.error, content.info to decorative.info)) {
                for (surface in listOf(colors.canvas, colors.surfaceSolid, colors.surfaceRaised)) {
                    val background = tint.copy(alpha = 0.14f).compositeOver(surface)
                    assertTrue("feedback text must meet AA after tinting", contrast(foreground, background) >= 4.5f)
                }
            }
        }
    }

    @Test
    fun identityTextAndOnFillColorsServeDifferentContrastRequirements() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            for (seed in IdentityColors.Presets + LumenColors.Brand) {
                val palette = IdentityColors.derive(seed, normalize = false)
                val foreground = colors.readableAccent(palette.solid)
                for (surface in listOf(colors.canvas, colors.surfaceSolid, colors.surfaceRaised)) {
                    assertTrue(contrast(foreground, palette.soft.compositeOver(surface)) >= 4.5f)
                }
                assertTrue(contrast(palette.onSolid, palette.solid) >= 4.5f)
            }
        }
    }

    @Test
    fun auxiliaryTextRemainsReadableOnPageCardAndInputSurfaces() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            for (surface in listOf(colors.canvas, colors.surfaceSolid, colors.surfaceRaised)) {
                for (background in listOf(surface, colors.fill1.compositeOver(surface), colors.fill2.compositeOver(surface))) {
                    val foreground = colors.label3.compositeOver(background)
                    val ratio = contrast(foreground, background)
                    assertTrue("dark=${colors.isDark}: auxiliary text $ratio < 4.5 on $background", ratio >= 4.5f)
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }
}
