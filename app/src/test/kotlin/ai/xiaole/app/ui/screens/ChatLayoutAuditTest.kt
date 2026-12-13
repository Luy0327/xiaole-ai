package ai.xiaole.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.AppearanceThemeMode
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.model.AgentChatUiState
import ai.xiaole.app.ui.model.AgentMessageUi
import ai.xiaole.app.ui.model.AgentModelPickerUiState
import ai.xiaole.app.ui.model.UserMessageUi
import ai.xiaole.app.ui.screens.home.AgentHomeScreen
import ai.xiaole.app.ui.testing.ComposeAuditHost
import java.io.File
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
class ChatLayoutAuditTest {
    @Test
    fun chatComposerLeavesSpaceForMessagesInReducedTransparency() {
        ComposeAuditHost().use { host ->
            host.setContent {
                AgentAppTheme(AppearanceSettings(themeMode = AppearanceThemeMode.DARK, reduceTransparency = true), provideGlassHost = true) {
                    Box(Modifier.fillMaxSize().background(Lumen.colors.canvas)) {
                        AgentHomeScreen(AgentChatUiState(messages = listOf(UserMessageUi("u", "Message above composer"),
                            AgentMessageUi("a", "Answer above composer")), input = "", isStreaming = false, thinkingEnabled = true),
                            AgentModelPickerUiState(), "layout-audit", {})
                    }
                }
            }
            val nodes = host.nodes()
            File("build/reports/ui-audit/chat-layout.txt").apply { parentFile!!.mkdirs() }.writeText(nodes.joinToString("\n") {
                "${it.boundsInWindow} ${it.config}"
            })
            host.screenshot("chat-layout-reduced-transparency")
            val input = nodes.first { it.config.getOrNull(SemanticsProperties.EditableText) != null }
            assertTrue("composer must stay near the bottom: ${input.boundsInWindow}", input.boundsInWindow.top > host.height / 2f)
            val message = nodes.first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == "Message above composer" } }
            assertTrue("message must remain above the composer", message.boundsInWindow.bottom < input.boundsInWindow.top)
        }
    }
}
