package ai.xiaole.app.ui.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class LumenFoundationTest {
    @Test
    fun oklabRoundTripKeepsColor() {
        listOf(Color(0xFF6A55FF), Color(0xFF0FB57E), Color(0xFFE0393E), Color(0xFF808080)).forEach { c ->
            val back = Oklab.toColor(Oklab.fromColor(c))
            assertEquals(c.red, back.red, 0.01f)
            assertEquals(c.green, back.green, 0.01f)
            assertEquals(c.blue, back.blue, 0.01f)
        }
    }

    @Test
    fun normalizeClampsLightnessAndChromaButKeepsHue() {
        listOf(Color(0xFF000044), Color(0xFFFFFF00), Color(0xFFFF0000), Color(0xFF7A7F80)).forEach { seed ->
            val n = Oklab.fromColor(IdentityColors.normalize(seed))
            assertTrue("L=${n.l}", n.l in IdentityColors.L_MIN - 0.01f..IdentityColors.L_MAX + 0.01f)
            assertTrue("C=${n.c}", n.c <= IdentityColors.C_MAX + 0.01f)
            val src = Oklab.fromColor(seed)
            if (src.c > 0.05f) {
                val dh = abs(((n.h - src.h + 540f) % 360f) - 180f)
                assertTrue("hue drift $dh", dh < 6f)
            }
        }
    }

    @Test
    fun presetsAreDistinctAndNeighboursFarApart() {
        val hues = IdentityColors.Presets.map { Oklab.fromColor(it).h }
        assertEquals(12, hues.distinctBy { (it / 5f).toInt() }.size)
        hues.zipWithNext().forEach { (a, b) ->
            val d = abs(((a - b + 540f) % 360f) - 180f)
            assertTrue("adjacent presets too close: $d", d >= 60f)
        }
    }

    @Test
    fun derivedPaletteFollowsSpec() {
        val p = IdentityColors.derive(Color(0xFF2F7BFF))
        assertEquals(0.12f, p.soft.alpha, 0.005f)
        assertEquals(4, p.aurora.size)
        assertTrue(Oklab.fromColor(p.glow).l > Oklab.fromColor(p.solid).l)
        assertTrue(IdentityColors.contrast(p.onSolid, p.solid) >= 3f)
        assertEquals(LumenColors.Brand, IdentityColors.Brand.solid)
    }

    @Test
    fun oklchLerpHitsEndpoints() {
        val a = Color(0xFF6A55FF)
        val b = Color(0xFF0FB57E)
        assertEquals(a, IdentityColors.lerp(a, b, 0f))
        assertEquals(b, IdentityColors.lerp(a, b, 1f))
        assertNotEquals(a, IdentityColors.lerp(a, b, 0.5f))
    }

    @Test
    fun vibrantSeedPreferredOverGreyBackground() {
        val grey = 0xFF808080.toInt()
        val red = 0xFFE02020.toInt()
        val pixels = IntArray(100) { if (it < 20) red else grey }
        val seed = IdentityColors.seedFromPixels(pixels)!!
        assertTrue(seed.red > seed.green + 0.3f)
        assertEquals(null, IdentityColors.seedFromPixels(IntArray(10)))
    }

    @Test
    fun motionLevelResolution() {
        assertEquals(MotionLevel.Off, resolveMotionLevel(MotionLevel.Full, systemAnimationsOff = true, powerSave = false))
        assertEquals(MotionLevel.Reduced, resolveMotionLevel(MotionLevel.Full, systemAnimationsOff = false, powerSave = true))
        assertEquals(MotionLevel.Off, resolveMotionLevel(MotionLevel.Off, systemAnimationsOff = false, powerSave = true))
        assertEquals(MotionLevel.Full, resolveMotionLevel(MotionLevel.Full, systemAnimationsOff = false, powerSave = false))
        assertTrue(resolveReduceTransparency(setting = false, systemHighContrast = true))
        assertFalse(resolveReduceTransparency(setting = false, systemHighContrast = false))
    }

    @Test
    fun glassFallsBackToSolidExceptChrome() {
        assertTrue(GlassRecipe.useSolid(GlassLevel.G1, reduceTransparency = true, hasBackdrop = true))
        assertTrue(GlassRecipe.useSolid(GlassLevel.G2, reduceTransparency = false, hasBackdrop = false))
        assertFalse(GlassRecipe.useSolid(GlassLevel.G3, reduceTransparency = false, hasBackdrop = true))
        assertFalse(GlassRecipe.useSolid(GlassLevel.G4, reduceTransparency = true, hasBackdrop = true))
        assertEquals(0.42f, GlassRecipe.tint(GlassLevel.G1, LumenColors.Light).alpha, 0.005f)
        assertEquals(0.74f, GlassRecipe.tint(GlassLevel.G3, LumenColors.Dark).alpha, 0.005f)
        assertEquals(LumenColors.ChromeTint.copy(alpha = 0.58f), GlassRecipe.tint(GlassLevel.G4, LumenColors.Light))
    }

    @Test
    fun lightLowPassAndTiltClamp() {
        assertEquals(0f, LumenLight.lowPass(0f, 10f, 0f), 0f)
        val half = LumenLight.lowPass(0f, 10f, 0.2f)
        assertEquals(5f, half, 0.01f)
        assertEquals(LightState.MAX_TILT, LumenLight.tiltOffset(100f), 0.001f)
        assertEquals(-LightState.MAX_TILT, LumenLight.tiltOffset(-100f), 0.001f)
        val dir = LightState.Default.direction
        assertTrue("default light is top-left", dir.x < 0f && dir.y < 0f)
        assertEquals(0.7f, LumenLight.intensity(isDark = true), 0f)
    }

    @Test
    fun concentricRadius() {
        assertEquals(14f, LumenRadius.concentric(LumenRadius.L, LumenSpace.X12).value, 0f)
        assertEquals(0f, LumenRadius.concentric(LumenRadius.Xs, LumenSpace.X12).value, 0f)
    }

    @Test
    fun scaledAlphaPreservesTokenAlpha() {
        val token = Color.Black.copy(alpha = 0.04f)
        assertEquals(0.04f, token.scaledAlpha(1f).alpha, 0.001f)
        assertEquals(0.02f, token.scaledAlpha(0.5f).alpha, 0.001f)
    }

    @Test
    fun interactiveLightAndDarkLayersMeetAaAfterAlphaComposition() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            val fill = composite(colors.fill1, colors.canvas)
            val secondary = composite(colors.label2, fill)
            assertTrue("${colors.isDark}: primary text contrast", contrast(colors.label1, fill) >= 4.5f)
            assertTrue("${colors.isDark}: secondary text contrast", contrast(secondary, fill) >= 4.5f)
        }
    }

    private fun composite(foreground: Color, background: Color): Color = Color(
        foreground.red * foreground.alpha + background.red * (1f - foreground.alpha),
        foreground.green * foreground.alpha + background.green * (1f - foreground.alpha),
        foreground.blue * foreground.alpha + background.blue * (1f - foreground.alpha),
        1f,
    )

    private fun contrast(first: Color, second: Color): Float {
        fun luminance(color: Color): Float = listOf(color.red, color.green, color.blue)
            .map { channel ->
                if (channel <= 0.03928f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)
            }
            .let { values -> 0.2126f * values[0] + 0.7152f * values[1] + 0.0722f * values[2] }
        val firstLuminance = luminance(first)
        val secondLuminance = luminance(second)
        return (maxOf(firstLuminance, secondLuminance) + 0.05f) /
            (minOf(firstLuminance, secondLuminance) + 0.05f)
    }
}
