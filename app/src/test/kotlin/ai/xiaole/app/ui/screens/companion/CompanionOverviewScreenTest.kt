package ai.xiaole.app.ui.screens.companion

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.CompanionLifeUiState
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import ai.xiaole.app.ui.model.CompanionStudioUiState
import ai.xiaole.app.ui.navigation.AppRoute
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
class CompanionOverviewScreenTest {
    @Test
    fun overviewShowsOnlyLoadedFactsAndRoutesToTheThreeSections() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val routes = mutableListOf<AppRoute>()

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                CompanionOverviewScreen(
                    life = CompanionLifeUiState(
                        isLoading = false,
                        ownerLabel = "Mira",
                        plans = emptyList(),
                        diary = "",
                    ),
                    relationship = CompanionRelationshipUiState(
                        isLoading = false,
                        ownerLabel = "Mira",
                        nickname = "",
                        anniversaries = emptyList(),
                    ),
                    people = CompanionPersonMemoryUiState(isLoading = false, ownerLabel = "Mira"),
                    studio = CompanionStudioUiState(isLoading = false, isAvailable = true),
                    onNavigate = routes::add,
                    onBack = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val nodes = semantics(activity.window.decorView)
        val texts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        assertTrue(texts.contains("Mira"))
        assertTrue(texts.contains(activity.getString(ai.xiaole.app.R.string.companion_studio_title)))
        assertTrue(texts.none { it.contains("Next contact") || it.contains("scheduled at") })

        nodes.forEach { node ->
            val label = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            val route = when (label) {
                activity.getString(ai.xiaole.app.R.string.companion_life_title) -> AppRoute.CompanionLife
                activity.getString(ai.xiaole.app.R.string.companion_relationship_title) -> AppRoute.CompanionRelationships
                activity.getString(ai.xiaole.app.R.string.person_memory_title) -> AppRoute.CompanionPersonMemory
                else -> null
            }
            if (route != null) {
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                    ?.action?.invoke()
            }
        }
        assertEquals(
            setOf(AppRoute.CompanionLife, AppRoute.CompanionRelationships, AppRoute.CompanionPersonMemory),
            routes.toSet(),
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
