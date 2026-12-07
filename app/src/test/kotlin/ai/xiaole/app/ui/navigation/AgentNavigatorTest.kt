package ai.xiaole.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

class AgentNavigatorTest {
    @Test
    fun deepLinkOpensFromChatAndBackStopsAtChat() {
        val stack = navBackStackOf(AppRoute.Chat, AppRoute.Settings)
        val navigator = AgentNavigator(stack)
        val target = AppRoute.TaskDetail("scheduled_task", "task-1")

        navigator.onDeepLink(target)

        assertEquals(listOf(AppRoute.Chat, target), stack.toList())
        assertTrue(navigator.pop())
        assertFalse(navigator.pop())
        assertEquals(listOf(AppRoute.Chat), stack.toList())
    }

    @Test
    fun nestedPagesReturnToTheirSource() {
        val stack = navBackStackOf(AppRoute.Chat)
        val navigator = AgentNavigator(stack)
        navigator.push(AppRoute.Settings)
        navigator.push(AppRoute.Capabilities)
        navigator.push(AppRoute.Capabilities)
        navigator.push(AppRoute.CapabilityDetail("companion"))

        assertEquals(
            listOf(AppRoute.Chat, AppRoute.Settings, AppRoute.Capabilities, AppRoute.CapabilityDetail("companion")),
            stack.toList(),
        )
        assertTrue(navigator.pop())
        assertEquals(AppRoute.Capabilities, navigator.current())
        assertTrue(navigator.pop())
        assertEquals(AppRoute.Settings, navigator.current())
    }

    @Test
    fun replacingChildOrReturningToChatPreservesTheRoot() {
        val stack = navBackStackOf(AppRoute.Chat, AppRoute.TaskInbox, AppRoute.ScheduledTaskEditor())
        val navigator = AgentNavigator(stack)
        val detail = AppRoute.TaskDetail("scheduled_task", "task-2")

        navigator.replace(detail)
        assertEquals(listOf(AppRoute.Chat, AppRoute.TaskInbox, detail), stack.toList())
        navigator.popToChat()
        assertEquals(listOf(AppRoute.Chat), stack.toList())
    }

    @Test
    fun returningToChatRestoresRootAfterAnEmptyRestoredStack() {
        val stack = navBackStackOf()
        val navigator = AgentNavigator(stack)

        navigator.popToChat()

        assertEquals(listOf(AppRoute.Chat), stack.toList())
    }

    @Test
    fun replacingRouteOnAnEmptyRestoredStackAddsChatRootFirst() {
        val stack = navBackStackOf()
        val navigator = AgentNavigator(stack)

        navigator.replace(AppRoute.Settings)

        assertEquals(listOf(AppRoute.Chat, AppRoute.Settings), stack.toList())
    }
}
