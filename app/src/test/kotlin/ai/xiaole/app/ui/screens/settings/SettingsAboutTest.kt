package ai.xiaole.app.ui.screens.settings

import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.testing.ComposeAuditHost
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36], qualifiers = "b+zh+Hans")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsAboutTest {
    @Test
    fun aboutOpensSeparateCodesAndCopiesOnlyTheGroupNumber() {
        ComposeAuditHost(height = 800).use { host ->
            ReflectionHelpers.setField(host.activity.applicationInfo, "localeConfigRes", R.xml.locales_config)
            host.setContent {
                AgentAppTheme(AppearanceSettings(reduceTransparency = true), provideGlassHost = true) {
                    SettingsScreen(host.activity, {}, {})
                }
            }
            val list = host.nodes().first { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
            list.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 100000f)
            host.pump(42)
            fun button(label: String) = requireNotNull(host.nodes().firstOrNull { node ->
                node.boundsInWindow.height > 0 && node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }) { "Missing visible action $label" }
            fun click(label: String) {
                assertTrue(button(label).config[SemanticsActions.OnClick].action!!.invoke())
                host.pump(40)
            }
            host.screenshot("settings-about")
            assertTrue(button("源代码").boundsInWindow.top < button("为爱发电打赏").boundsInWindow.top)
            assertTrue(button("为爱发电打赏").boundsInWindow.top < button("QQ群").boundsInWindow.top)
            click("为爱发电打赏")
            button("保存到相册")
            host.screenshot("settings-tip")
            click("关闭")
            click("QQ群")
            host.screenshot("settings-qq")
            click("复制群号")
            val clipboard = host.activity.getSystemService(ClipboardManager::class.java)
            assertEquals("567058874", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }
}
