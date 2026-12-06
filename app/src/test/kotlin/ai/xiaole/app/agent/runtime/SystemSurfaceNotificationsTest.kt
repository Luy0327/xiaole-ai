package ai.xiaole.app.agent.runtime

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import ai.xiaole.app.R
import ai.xiaole.app.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SystemSurfaceNotificationsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        manager.cancelAll()
        PendingDecisionNotificationCenter.resetForTest()
    }

    @Test
    fun pendingDecisionNotificationUsesExistingConversationRouteAndOnlyAnOpenAction() {
        val delivery = PendingDecisionNotificationCenter.present(
            context,
            listOf(
                PendingDecisionNotice(
                    decisionId = "dec-1",
                    taskId = "task-1",
                    runId = "run-1",
                    actionScope = "向商户支付 88 元",
                    risk = DecisionRisk.PAYMENT,
                    conversationId = "conv-7",
                    destination = DecisionDestination.CONVERSATION,
                ),
            ),
        ).single()

        assertEquals(NotificationDelivery.DELIVERED, delivery)
        val notification = requireNotNull(manager.activeNotifications.singleOrNull()).notification
        assertEquals(context.getString(R.string.ui2_system_s02_title), notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(context.getString(R.string.ui2_system_s02_action), notification.actions.single().title.toString())
        assertEquals(
            context.getString(R.string.ui2_system_s02_action),
            notification.actions.single().title.toString(),
        )
        val allVisibleText = buildString {
            append(notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty())
            append(notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
            notification.actions.forEach { append(it.title) }
        }
        assertFalse(allVisibleText.contains("允许"))
        assertFalse(allVisibleText.contains("通过"))
        assertFalse(allVisibleText.contains("自动"))

        val intent = shadowOf(notification.contentIntent).savedIntent
        assertEquals(MainActivity.ACTION_OPEN_DECISION, intent.action)
        assertEquals("conv-7", intent.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
        assertEquals("dec-1", intent.getStringExtra(MainActivity.EXTRA_DECISION_ID))
        assertEquals("task-1", intent.getStringExtra(MainActivity.EXTRA_DECISION_TASK_ID))
        assertEquals("run-1", intent.getStringExtra(MainActivity.EXTRA_DECISION_RUN_ID))
    }

    @Test
    fun resolvingDecisionCancelsItsNotification() {
        PendingDecisionNotificationCenter.present(
            context,
            listOf(
                PendingDecisionNotice(
                    decisionId = "dec-2",
                    taskId = "task-2",
                    runId = "run-2",
                    actionScope = "发送消息",
                    destination = DecisionDestination.APP_HOME,
                ),
            ),
        )
        assertEquals(1, manager.activeNotifications.size)

        PendingDecisionNotificationCenter.resolve(context, "dec-2")

        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test
    fun repeatedProjectionDoesNotReplaceExistingNotification() {
        val notice = PendingDecisionNotice(
            decisionId = "dec-3",
            taskId = "task-3",
            runId = "run-3",
            actionScope = "发送消息",
            destination = DecisionDestination.SCHEDULED_TASK,
        )

        PendingDecisionNotificationCenter.present(context, listOf(notice))
        val first = manager.activeNotifications.single().notification
        PendingDecisionNotificationCenter.present(context, listOf(notice))
        val second = manager.activeNotifications.single().notification

        assertEquals(first.`when`, second.`when`)
        assertEquals(1, manager.activeNotifications.size)
    }
}
