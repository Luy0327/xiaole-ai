package ai.xiaole.app.ui.screens.diagnostics

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.agent.device.RootAccessState
import ai.xiaole.app.agent.device.RootAccessStatus
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.PermissionHealthItemUi
import ai.xiaole.app.ui.model.PermissionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class SystemHealthScreenTest {
    @Test
    fun displaysKnownPermissionRootAndExplicitUnknownWorkerState() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        var openedPermissionId: String? = null
        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                SystemHealthScreen(
                    permissions = listOf(
                        PermissionHealthItemUi("overlay", "Overlay access", "Required by floating assistant", PermissionStatusUi.Missing, "Open settings"),
                    ),
                    root = RootAccessState(status = RootAccessStatus.DENIED, reasonCode = "ROOT_DENIED"),
                    worker = null,
                    appVersion = "test-version",
                    onBack = {},
                    onRefresh = {},
                    onOpenPermission = { openedPermissionId = it },
                    onRequestRoot = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val texts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertTrue(texts.contains("Overlay access"))
        assertTrue("Expected root reason code in $texts", texts.any { it.contains("ROOT_DENIED") })
        assertTrue(texts.contains(activity.getString(R.string.ui2_diagnostics_worker_unknown)))
        assertTrue(texts.contains("test-version"))

        val overlayRow = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Overlay access" }
        }
        assertNotNull(overlayRow)
        assertEquals(true, overlayRow!!.config[SemanticsActions.OnClick].action?.invoke())
        assertEquals("overlay", openedPermissionId)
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
