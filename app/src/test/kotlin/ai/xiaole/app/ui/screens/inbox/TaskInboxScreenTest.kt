package ai.xiaole.app.ui.screens.inbox

import ai.xiaole.app.ui.navigation.AppRoute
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
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.screens.scheduled.ScheduledTaskUiFormatting
import ai.xiaole.app.ui.state.TaskInboxSource
import ai.xiaole.app.ui.state.TaskInboxTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class TaskInboxScreenTest {
    @Test
    fun tappingPendingDecisionRowOpensDecisionInsteadOfTask() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        var openedTask = false
        var openedDecision = false

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskInboxScreen(
                    tasks = listOf(task(ScheduledTaskRunStatus.WAITING_FOR_DECISION, "decision-1")),
                    onBack = {},
                    onOpenTask = { openedTask = true },
                    onOpenDecision = { openedDecision = true },
                    initialSegment = AppRoute.Tasks.Segment.ATTENTION,
                    onNavigate = {},
                    onCreateScheduled = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val row = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Inbox task" }
        }
        assertNotNull(row)
        row!!.config[SemanticsActions.OnClick].action?.invoke()

        assertEquals(false, openedTask)
        assertEquals(true, openedDecision)
        controller.pause().stop().destroy()
    }

    @Test
    fun taskRowShowsItsRealUpdateTime() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val updatedAt = System.currentTimeMillis()

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskInboxScreen(
                    tasks = listOf(task(ScheduledTaskRunStatus.FAILED, null).copy(updatedAt = updatedAt)),
                    onBack = {},
                    onOpenTask = {},
                    onOpenDecision = {},
                    initialSegment = AppRoute.Tasks.Segment.ATTENTION,
                    onNavigate = {},
                    onCreateScheduled = {},
                )
            }
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        layout(activity)

        val expectedTime = ScheduledTaskUiFormatting.formatTimestamp(updatedAt)
        val visibleTexts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertEquals(true, expectedTime in visibleTexts)
        controller.pause().stop().destroy()
    }

    private fun task(status: ScheduledTaskRunStatus, decisionId: String?) = TaskInboxTask(
        id = "task-1",
        title = "Inbox task",
        source = TaskInboxSource.CHAT,
        lastStatus = status,
        updatedAt = 100L,
        lastRunAt = 100L,
        summary = "Task summary",
        pendingDecisionId = decisionId,
        runId = "run-1",
        conversationId = "conversation-1",
    )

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
