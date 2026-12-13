package ai.xiaole.app.ui.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import ai.xiaole.app.ui.markdown.MarkdownTone
import ai.xiaole.app.ui.markdown.rememberMarkdownStyle
import ai.xiaole.app.ui.design.contentContrast
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeFamily
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.ui.components.StatusSuccess
import ai.xiaole.app.ui.design.Lumen
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class LumenThemeCoherenceTest {
    @Test
    fun unavailableActionsStayReadableAndDistinctAcrossThemeFamiliesAndMonet() {
        val variants = AppearanceThemeFamily.entries.flatMap { family ->
            listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK).map { mode ->
                AppearanceSettings(themeFamily = family, themeMode = mode, monetEnabled = false)
            }
        } + listOf(
            AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = true),
            AppearanceSettings(themeMode = AppearanceThemeMode.DARK, monetEnabled = true),
            AppearanceSettings(themeMode = AppearanceThemeMode.DARK, monetEnabled = true, pureBlackEnabled = true),
        )
        for (variant in variants) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            try {
                var observed: top.yukonga.miuix.kmp.theme.Colors? = null
                controller.get().setContent {
                    AgentAppTheme(variant) {
                        val colors = MiuixTheme.colorScheme
                        SideEffect { observed = colors }
                    }
                }
                shadowOf(android.os.Looper.getMainLooper()).idle()
                val c = requireNotNull(observed)
                for (surface in listOf(c.background, c.surfaceContainer, c.surfaceContainerHighest)) {
                    for ((text, fill) in listOf(c.disabledOnPrimaryButton to c.disabledPrimaryButton,
                        c.disabledOnSecondaryVariant to c.disabledSecondaryVariant, c.disabledOnSurface to Color.Transparent)) {
                        val background = fill.compositeOver(surface)
                        val ratio = contentContrast(text, background)
                        org.junit.Assert.assertTrue("$variant: unavailable action $ratio", ratio >= 4.5f)
                        org.junit.Assert.assertNotEquals(c.primary, background)
                    }
                }
            } finally { controller.pause().stop().destroy() }
        }
    }

    @Test
    fun markdownSupportingTextRemainsReadableInBothTonesAndThemes() {
        for (mode in listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK)) {
            for (tone in MarkdownTone.entries) {
                val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
                try {
                    var observed: Pair<Map<String, Color>, List<Color>>? = null
                    controller.get().setContent {
                        AgentAppTheme(AppearanceSettings(themeMode = mode)) {
                            val style = rememberMarkdownStyle(tone)
                            val colors = Lumen.colors
                            SideEffect {
                                observed = mapOf(
                                    "body" to style.textColor,
                                    "secondary" to style.secondaryColor,
                                    "quote" to style.quoteTextColor,
                                    "marker" to style.markerColor,
                                    "link" to style.inline.linkColor,
                                ) to listOf(colors.canvas, colors.surfaceSolid, colors.surfaceRaised,
                                    style.quoteBackground.compositeOver(colors.canvas), style.codeBackground,
                                    style.codeHeaderBackground.compositeOver(style.codeBackground),
                                    style.tableHeaderBackground.compositeOver(colors.canvas))
                            }
                        }
                    }
                    shadowOf(android.os.Looper.getMainLooper()).idle()
                    val (foregrounds, backgrounds) = requireNotNull(observed)
                    for ((role, color) in foregrounds) for (background in backgrounds) {
                        val ratio = contentContrast(color, background)
                        org.junit.Assert.assertTrue("$mode/$tone/$role on $background contrast $ratio", ratio >= 4.5f)
                    }
                } finally { controller.pause().stop().destroy() }
            }
        }
    }

    @Test
    fun pageControlsAndLegacySurfacesResolveTheSameTheme() {
        for (family in AppearanceThemeFamily.entries) {
            for (mode in listOf(AppearanceThemeMode.LIGHT, AppearanceThemeMode.DARK)) {
                val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
                try {
                    var observed: List<Color>? = null
                    controller.get().setContent {
                        AgentAppTheme(AppearanceSettings(themeFamily = family, themeMode = mode)) {
                            val lumen = Lumen.colors
                            val identity = Lumen.identity
                            val miuix = MiuixTheme.colorScheme
                            val ui2 = LocalUi2ColorTokens.current
                            SideEffect {
                                observed = listOf(lumen.canvas, miuix.background, ui2.bgPage,
                                    identity.solid, miuix.primary, lumen.surfaceSolid, miuix.surfaceContainer)
                            }
                        }
                    }
                    shadowOf(android.os.Looper.getMainLooper()).idle()
                    val colors = requireNotNull(observed)
                    assertEquals("$family/$mode page", colors[0], colors[1])
                    assertEquals("$family/$mode legacy page", colors[0], colors[2])
                    assertEquals("$family/$mode accent", colors[3], colors[4])
                    assertEquals("$family/$mode card", colors[5], colors[6])
                } finally {
                    controller.pause().stop().destroy()
                }
            }
        }
    }
}
