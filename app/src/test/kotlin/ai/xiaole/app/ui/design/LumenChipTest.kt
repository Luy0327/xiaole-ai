package ai.xiaole.app.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LumenChipTest {
    @Test
    fun chipTextStyleUsesTheSelectedAndUnselectedLumenColors() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            assertEquals(
                colors.label1,
                lumenChipTextStyle(colors, IdentityColors.Brand, selected = true, enabled = true).color,
            )
            assertEquals(
                colors.label2,
                lumenChipTextStyle(colors, IdentityColors.Brand, selected = false, enabled = true).color,
            )
        }
    }

    @Test
    fun disabledChipLabelsRemainReadableOnBothCardsAndCanvas() {
        for (colors in listOf(LumenColors.Light, LumenColors.Dark)) {
            for (selected in listOf(false, true)) {
                val style = lumenChipTextStyle(colors, IdentityColors.Brand, selected, enabled = false)
                for (surface in colors.contentSurfaces()) {
                    assertTrue("disabled label on $surface", contentContrast(style.color, surface) >= 4.5f)
                }
            }
        }
    }
}
