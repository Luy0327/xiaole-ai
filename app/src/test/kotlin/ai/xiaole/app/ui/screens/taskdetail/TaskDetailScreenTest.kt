package ai.xiaole.app.ui.screens.taskdetail

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import ai.xiaole.app.R
import ai.xiaole.app.XiaoleApp
import ai.xiaole.app.agent.runtime.decision.OnReject
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.data.model.AppearanceSettings
import ai.xiaole.app.data.model.ScheduledTaskRunStatus
import ai.xiaole.app.ui.app.AgentAppTheme
import ai.xiaole.app.ui.model.TaskDetailDecision
import ai.xiaole.app.ui.model.TaskDetailUi
import ai.xiaole.app.ui.model.TaskDetailUiState
import ai.xiaole.app.ui.model.TaskDetailReceipt
import ai.xiaole.app.ui.model.TaskDetailTimelineEntry
import ai.xiaole.app.ui.navigation.AppRoute
import ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TaskDetailScreenTest {
    @Test
    fun loadingSourceDetailShowsLoadingFeedback() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "system",
                    taskId = "loading-task",
                    detailState = TaskDetailUiState.Loading,
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onBack = {},
                )
            }
        }
        looper.idle()
        layout(activity)

        val texts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertTrue(texts.any { it == activity.getString(R.string.ui2_taskdetail_loading) })
        controller.pause().stop().destroy()
    }

    @Test
    fun systemDetailShowsSummaryButNoScheduledControls() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        val state = ready(source = "system")

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "system",
                    taskId = "system-task",
                    detailState = state,
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onOpenDecision = {},
                    onBack = {},
                )
            }
        }
        looper.idle()
        layout(activity)
        val nodes = semantics(activity.window.decorView)
        val texts = nodes.mapNotNull { it.config.getOrNull(SemanticsProperties.Text) }
            .flatten().map { it.text }

        assertTrue(texts.any { it.contains("Task summary") })
        assertFalse(texts.any { it.contains("Run now") || it.contains("Delete task") || it.contains("Edit") })
        assertTrue(texts.any { it.contains("Receipt summary") })
        assertTrue(texts.any { it.contains("Target account") })
        assertTrue(texts.any { it.contains("Previous result") })

        controller.pause().stop().destroy()
    }

    @Test
    fun scheduledIsolatedRunDetailDoesNotOfferPlanControls() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "scheduled_task",
                    taskId = "run-1",
                    runId = "run-1",
                    readOnly = true,
                    detailState = ready("scheduled_task"),
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onBack = {},
                )
            }
        }
        looper.idle()
        layout(activity)
        val texts = semantics(activity.window.decorView)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }

        assertTrue(texts.any { it.contains("Task summary") })
        assertFalse(texts.any { it.contains("Run now") || it.contains("Delete task") || it.contains("Edit") })
        controller.pause().stop().destroy()
    }

    @Test
    fun systemDetailDecisionActionOpensDecisionSheet() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        var opened: List<String?>? = null

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "system",
                    taskId = "system-task",
                    detailState = ready("system", acknowledged = true),
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onOpenDetailDecision = { decisionId, taskId, runId, conversationId ->
                        opened = listOf(decisionId, taskId, runId, conversationId)
                    },
                    onBack = {},
                )
            }
        }
        looper.idle()
        layout(activity)
        val button = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text == activity.getString(R.string.ui2_taskdetail_review_decision)
                }
        }

        assertTrue(button != null)
        button!!.config[SemanticsActions.OnClick].action?.invoke()
        assertEquals(listOf("decision-1", "system-task", "run-1", "conversation-9"), opened)
        controller.pause().stop().destroy()
    }

    @Test
    fun completedDetailCanOpenItsOriginalConversationWithoutAckingOnDetailOpen() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        var openedConversation: Triple<String?, String, String>? = null

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "system",
                    taskId = "system-task",
                    detailState = ready("system", acknowledged = true),
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onOpenConversation = { source, key, runId -> openedConversation = Triple(source, key, runId) },
                    onBack = {},
                )
            }
        }
        looper.idle()
        layout(activity)
        val button = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text == activity.getString(R.string.ui2_taskdetail_open_conversation)
                }
        }

        assertTrue(button != null)
        assertEquals(true, button!!.config[SemanticsActions.OnClick].action?.invoke())
        looper.idle()
        assertEquals(Triple("test_system_source", "conversation-9", "run-1"), openedConversation)
        controller.pause().stop().destroy()
    }

    @Test
    fun missingSystemTaskShowsBackAction() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        var backCount = 0

        activity.setContent {
            AgentAppTheme(AppearanceSettings()) {
                TaskDetailScreen(
                    sourceType = "system",
                    taskId = "missing",
                    detailState = TaskDetailUiState.Missing,
                    onNavigate = {},
                    onOpenRun = { _, _, _ -> },
                    onBack = { backCount++ },
                )
            }
        }
        looper.idle()
        layout(activity)
        val backNode = semantics(activity.window.decorView).firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it == activity.getString(R.string.action_back) } == true
        }

        assertTrue(backNode != null)
        assertEquals(true, backNode!!.config[SemanticsActions.OnClick].action?.invoke())
        assertEquals(1, backCount)
        controller.pause().stop().destroy()
    }

    private fun ready(source: String, acknowledged: Boolean = false) = TaskDetailUiState.Ready(
        TaskDetailUi(
            sourceType = source,
            sourceTaskId = "$source-task",
            runId = "run-1",
            title = "System task",
            status = ScheduledTaskRunStatus.DELIVERED,
            createdAt = 100L,
            summary = "Task summary",
            conversationId = "conversation-9",
            archiveSource = "test_system_source",
            acknowledgeRuntimeResult = acknowledged,
            pendingDecision = TaskDetailDecision(
                decisionId = "decision-1",
                taskId = "$source-task",
                runId = "run-1",
                actionScope = "Send message",
                onReject = OnReject.END_RUN,
                conversationId = "conversation-9",
            ),
            receipts = listOf(
                TaskDetailReceipt(
                    id = "receipt-1",
                    runId = "run-1",
                    taskId = "$source-task",
                    decisionId = "decision-1",
                    toolName = "send_message",
                    domain = AutonomyDomain.EXTERNAL_ACTIONS,
                    risk = ActionRisk.HIGH,
                    reversible = false,
                    target = "Target account",
                    summary = "Receipt summary",
                    createdAt = 90L,
                ),
            ),
            timeline = listOf(
                TaskDetailTimelineEntry(
                    runId = "run-0",
                    status = ScheduledTaskRunStatus.DELIVERED,
                    createdAt = 80L,
                    summary = "Previous result",
                ),
            ),
        ),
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
