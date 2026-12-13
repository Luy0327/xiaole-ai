package ai.xiaole.app.ui.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceMotionLevel
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.model.ConversationModeUi
import ai.xiaole.app.ui.model.ConversationPaneUiState
import ai.xiaole.app.ui.model.ConversationSummaryUi
import ai.xiaole.app.ui.navigation.AppRoute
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
class MediumNavigationAuditTest {
    @Test
    fun expandedRailMenuAndRenameStayAboveTheProductionShell() {
        ComposeAuditHost(width = 600, height = 800).use { host ->
            var renamed = 0
            var deleted = 0
            val conversation = ConversationSummaryUi("audit", "Audit conversation", "Preview", "Today", mode = ConversationModeUi.Chat)
            host.setContent {
                CompositionLocalProvider(LocalWindowInfo provides object : WindowInfo {
                    override val isWindowFocused = true
                    override val containerSize = IntSize(600, 800)
                }) {
                    AgentAppTheme(AppearanceSettings(motionLevel = AppearanceMotionLevel.OFF, reduceTransparency = true), provideGlassHost = true) {
                        AgentAppShell(currentRoute = AppRoute.Chat, isCurrentRoute = true,
                            conversationPaneState = ConversationPaneUiState(listOf(conversation), "audit", ""),
                            isConversationPaneOpen = false, onBack = {}, onOpenConversationPane = {}, onDismissConversationPane = {},
                            onSearchConversations = {}, onNewConversation = {}, onOpenTerminal = {}, onOpenBrowser = {},
                            onSelectConversation = {}, onConversationTogglePin = {}, onConversationRename = { renamed++ },
                            onConversationExport = {}, onConversationDelete = { deleted++ }, onOpenCapabilities = {}, onOpenSkills = {},
                            onOpenTaskInbox = {}, taskAttentionCount = 0, onOpenCharacters = {}, onOpenPermissions = {},
                            onOpenSettings = {}, onOpenModelProviders = {}) { Box(Modifier.fillMaxSize()) }
                    }
                }
            }
            fun click(label: String) {
                val node = host.nodes().firstOrNull { node ->
                    (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                        label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) &&
                        node.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertTrue("Action must be reachable in the activity overlay: $label", node != null)
                node!!.config[SemanticsActions.OnClick].action!!.invoke()
                host.pump(40)
            }
            click(host.activity.getString(R.string.ui_expand_navigation))
            click(host.activity.getString(R.string.action_more))
            click(host.activity.getString(R.string.action_rename))
            assertEquals(1, renamed)
            assertFalse("navigation must close before the root rename confirmation", host.nodes().any {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == conversation.title }
            })
            click(host.activity.getString(R.string.ui_expand_navigation))
            click(host.activity.getString(R.string.action_more))
            click(host.activity.getString(R.string.action_delete))
            assertEquals(1, deleted)
            assertFalse("navigation must close before the root delete confirmation", host.nodes().any {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == conversation.title }
            })
            host.screenshot("medium-navigation-after-rename")
        }
    }
}
