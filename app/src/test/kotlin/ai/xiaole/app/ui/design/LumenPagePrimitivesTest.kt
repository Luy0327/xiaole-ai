package ai.xiaole.app.ui.design

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class LumenPagePrimitivesTest {
    @Test
    fun settingRowExposesTitleSummaryAndClickAction() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        var clickCount = 0

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                LumenSettingRow(
                    title = "Remembered people",
                    summary = "People the assistant remembers",
                    onClick = { clickCount++ },
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val nodes = semantics(activity.window.decorView)
        val row = nodes.firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Remembered people" }
        }

        assertTrue("setting row must expose its title", nodes.any { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Remembered people" }
        })
        assertTrue("setting row must expose its summary", nodes.any { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "People the assistant remembers" }
        })
        assertTrue("setting row must expose one clickable semantic node", row != null)
        row?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertEquals(1, clickCount)
        controller.pause().stop().destroy()
    }

    @Test
    fun lumenSwitchExposesRoleAndCurrentToggleState() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                LumenSwitch(checked = true, onCheckedChange = {})
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val switch = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState) != null
        }
        assertEquals(Role.Switch, switch?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role))
        assertEquals(
            ToggleableState.On,
            switch?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState),
        )
        controller.pause().stop().destroy()
    }

    private fun layout(activity: ComponentActivity) {
        val decor = activity.window.decorView
        val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(width, height)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun semantics(root: View): List<androidx.compose.ui.semantics.SemanticsNode> {
        val result = mutableListOf<androidx.compose.ui.semantics.SemanticsNode>()
        fun visit(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootNode = owner.javaClass.getMethod("getRootSemanticsNode").invoke(owner)
                            as androidx.compose.ui.semantics.SemanticsNode
                        fun add(node: androidx.compose.ui.semantics.SemanticsNode) {
                            result += node
                            node.children.forEach(::add)
                        }
                        add(rootNode)
                    }
                }
            }
            if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(root)
        return result
    }
}
