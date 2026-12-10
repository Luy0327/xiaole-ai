package ai.xiaole.app.ui.screens.memory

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
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.AgentMemoryAction
import ai.xiaole.app.ui.model.AgentMemoryUiState
import ai.xiaole.app.ui.model.MemoryScopeUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class AgentMemoryScreenScopeTest {
    @Test
    fun selectingCharacterEmitsScopeAction() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val actions = mutableListOf<AgentMemoryAction>()

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                AgentMemoryScreen(
                    state = AgentMemoryUiState(
                        isLoading = false,
                        savedContent = "Assistant memory",
                        draft = "Assistant memory",
                        scope = MemoryScopeUi.Assistant,
                        availableRoleScope = MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
                    ),
                    onAction = actions::add,
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val characterTab = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text == "Mira"
                }
        }
        assertTrue(characterTab != null)
        characterTab!!.config[SemanticsActions.OnClick].action?.invoke()
        assertEquals(listOf(AgentMemoryAction.SelectScope(MemoryScopeUi("role_1", "Mira"))), actions)
        controller.pause().stop().destroy()
    }

    @Test
    fun roleScopeShowsFactsWithoutLeakingCharacterStoryMemory() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                AgentMemoryScreen(
                    state = AgentMemoryUiState(
                        isLoading = false,
                        savedContent = "",
                        draft = "",
                        scope = MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
                        availableRoleScope = MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
                        structuredFacts = listOf("Reality fact"),
                        structuredFactItems = listOf(
                            ai.xiaole.app.ui.model.StructuredFactUi("atom-1", 1, "Reality fact", false),
                        ),
                    ),
                    onAction = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val nodes = semantics(activity.window.decorView)
        val texts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        assertTrue(texts.contains(activity.getString(R.string.memory_scope_character_read_only)))
        assertTrue(texts.none { it == activity.getString(R.string.memory_clear) })
        assertTrue(texts.none { it == "MEMORY.md" })
        assertTrue("Expected character facts in $texts", texts.any { it.contains("Reality fact") })
        assertTrue(texts.none { it == "Character story memory must not appear" })
        assertFalse(texts.any { it.contains("Character story memory") })
        assertFalse(nodes.any { it.config.contains(SemanticsActions.SetText) })
        controller.pause().stop().destroy()
    }

    @Test
    fun readOnlyRoleScopeDoesNotLoadStoryDocument() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                AgentMemoryScreen(
                    state = AgentMemoryUiState(
                        isLoading = false,
                        scope = MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
                        availableRoleScope = MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
                        structuredFacts = listOf("Reality fact"),
                        structuredFactItems = listOf(
                            ai.xiaole.app.ui.model.StructuredFactUi("atom-1", 1, "Reality fact", false),
                        ),
                    ),
                    onAction = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)
        val texts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }

        assertFalse(texts.contains("MEMORY.md"))
        assertTrue("Expected character facts in $texts", texts.any { it.contains("Reality fact") })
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
