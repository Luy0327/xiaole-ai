package ai.xiaole.app.ui.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentAppThemeTest {
    @Test
    fun miuixPreferenceRoles_useTheLumenSettingsScale() {
        val styles = lumenMiuixTextStyles()

        assertEquals(16f, styles.headline1.fontSize.value, 0.01f)
        assertEquals(13f, styles.body2.fontSize.value, 0.01f)
        assertEquals(13f, styles.subtitle.fontSize.value, 0.01f)
        assertEquals(30f, styles.title1.fontSize.value, 0.01f)
    }
}
