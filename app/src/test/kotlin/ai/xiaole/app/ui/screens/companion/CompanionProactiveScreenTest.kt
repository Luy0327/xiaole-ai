package ai.xiaole.app.ui.screens.companion

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceMotionLevel
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.design.contentContrast
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import ai.xiaole.app.ui.testing.ComposeAuditHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompanionProactiveScreenTest {
    @Test
    fun selectedIntensityRemainsEnabledAndReadableInBothThemes() {
        for ((name, themeMode) in listOf(
            "light" to AppearanceThemeMode.LIGHT,
            "dark" to AppearanceThemeMode.DARK,
        )) {
            val actions = mutableListOf<CompanionRelationshipAction>()
            ComposeAuditHost(width = 360, height = 800).use { host ->
                host.setContent {
                    AgentAppTheme(
                        AppearanceSettings(
                            themeMode = themeMode,
                            motionLevel = AppearanceMotionLevel.OFF,
                            reduceTransparency = true,
                            tiltLightEnabled = false,
                        ),
                    ) {
                        CompanionProactiveScreen(
                            state = CompanionRelationshipUiState(
                                isLoading = false,
                                proactiveEnabled = true,
                                proactiveIntensity = 1,
                            ),
                            onAction = actions::add,
                            onRefresh = {},
                        )
                    }
                }

                val nodes = host.nodes()
                val standardText = nodes.firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Standard" }
                } ?: error("selected intensity label must be present")
                val textBounds = standardText.boundsInWindow
                val standardControl = nodes.asSequence()
                    .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                    .filter { control ->
                        val bounds = control.boundsInWindow
                        bounds.left <= textBounds.left && bounds.top <= textBounds.top &&
                            bounds.right >= textBounds.right && bounds.bottom >= textBounds.bottom
                    }
                    .minByOrNull { it.boundsInWindow.width * it.boundsInWindow.height }
                    ?: error("selected intensity must remain an interactive control")

                assertFalse("selected intensity is not a disabled action in $name mode",
                    standardControl.config.contains(SemanticsProperties.Disabled))

                val layouts = mutableListOf<TextLayoutResult>()
                standardText.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val foreground = layouts.firstOrNull()?.layoutInput?.style?.color
                    ?: error("selected intensity must expose its rendered text color")
                val bitmap = host.screenshot("proactive-selected-$name")
                val histogram = HashMap<Int, Int>()
                for (y in textBounds.top.toInt() until textBounds.bottom.toInt() step 2) {
                    for (x in textBounds.left.toInt() until textBounds.right.toInt() step 2) {
                        if (x in 0 until bitmap.width && y in 0 until bitmap.height) {
                            val pixel = bitmap.getPixel(x, y)
                            histogram[pixel] = (histogram[pixel] ?: 0) + 1
                        }
                    }
                }
                val background = Color(histogram.maxBy { it.value }.key)
                assertTrue("selected intensity text contrast is at least 4.5:1 in $name mode",
                    contentContrast(foreground, background) >= 4.5f)

                standardControl.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                assertTrue("selected intensity remains actionable in $name mode",
                    actions.contains(CompanionRelationshipAction.ProactiveIntensityChanged(1)))
            }
        }
    }

    @Test
    fun intensityLabelsStaySingleLineAtNarrowLargeText() {
        ComposeAuditHost(width = 320, height = 800, fontScale = 1.3f).use { host ->
            host.setContent {
                AgentAppTheme(
                    AppearanceSettings(
                        themeMode = AppearanceThemeMode.LIGHT,
                        motionLevel = AppearanceMotionLevel.OFF,
                        reduceTransparency = true,
                        tiltLightEnabled = false,
                    ),
                ) {
                    CompanionProactiveScreen(
                        state = CompanionRelationshipUiState(
                            isLoading = false,
                            proactiveEnabled = true,
                            proactiveIntensity = 1,
                        ),
                        onAction = {},
                        onRefresh = {},
                    )
                }
            }

            val nodes = host.nodes()
            for (label in listOf("Low", "Standard", "High")) {
                val node = nodes.firstOrNull { candidate ->
                    candidate.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                } ?: error("$label intensity label must be present")
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val textLayout = layouts.firstOrNull() ?: error("$label must expose its text layout")
                assertEquals("$label must not wrap inside its intensity chip", 1, textLayout.lineCount)
            }
            host.screenshot("proactive-narrow130")
        }
    }

}
