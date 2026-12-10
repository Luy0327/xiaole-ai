package ai.xiaole.app.ui.screens.dashboard

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.ToolItemUi
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class CapabilityDetailScreenTest {
    @Test
    fun toolRowsShowCurrentRuntimeAvailability() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val card = buildCapabilityCards(
            listOf(
                ai.xiaole.app.ui.model.ToolGroupUi(
                    id = "runtime-test",
                    title = "Runtime test",
                    tools = listOf(
                        ToolItemUi("search_files", "Search files", "Find a file"),
                        ToolItemUi("web_search", "Search web", "Find pages"),
                    ),
                ),
            ),
            isEnabled = { false },
        ).single()

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                CapabilityDetailScreen(
                    card = card,
                    grants = object : CapabilityGrantStore {
                        override fun hasExplicitAssignments() = true
                        override fun isEnabled(toolId: String) = false
                        override fun setEnabled(toolIds: Collection<String>, enabled: Boolean) = Unit
                    },
                    runtimeCapabilities = AgentToolCapabilities(rootAvailable = false),
                    onBack = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val texts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertTrue("Expected Root requirement in $texts", texts.any { it.contains(activity.getString(R.string.ui2_capability_root_required)) })
        assertTrue("Expected availability in $texts", texts.any { it.contains(activity.getString(R.string.ui2_capability_available)) })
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
