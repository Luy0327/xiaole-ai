package ai.xiaole.app.ui.screens.companion

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.CompanionPersonMemoryAction
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.PersonCardUi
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
class CompanionPersonMemoryScreenTest {
    @Test
    fun cardGridShowsPersonAndSelectionOpensDetailAction() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val actions = mutableListOf<CompanionPersonMemoryAction>()
        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                CompanionPersonMemoryScreen(
                    state = CompanionPersonMemoryUiState(
                        isLoading = false,
                        ownerLabel = "Mira",
                        personCards = listOf(
                            PersonCardUi(
                                userId = "local",
                                displayName = "小林",
                                addressName = "阿林",
                                relationLabel = "朋友",
                                note = "",
                                weight = 70,
                                band = "important",
                                weightSource = "manual",
                                memoryCount = 3,
                                updatedAt = 100L,
                            ),
                        ),
                    ),
                    onRefresh = {},
                    onAction = actions::add,
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val nodes = semantics(activity.window.decorView)
        assertTrue(nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .any { it.text == "小林" })
        nodes.forEach { node ->
            val hasPersonText = node.config.getOrNull(SemanticsProperties.Text)
                .orEmpty().any { it.text == "小林" }
            if (hasPersonText) {
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
        }
        assertTrue(actions.contains(CompanionPersonMemoryAction.SelectPerson("local")))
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
                if (child != null) runCatching {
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
            if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(root)
        return result
    }
}
