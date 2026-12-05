package ai.xiaole.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

class AgentNavigatorTest {
    @Test
    fun topLevelSectionsKeepIndependentBackStacks() {
        val backStack = navBackStackOf(AppRoute.Dashboard)
        val navigator = AgentNavigator(backStack)
        navigator.push(AppRoute.Chat)
        navigator.push(AppRoute.Settings)

        navigator.selectTopLevel(AppRoute.Workbench)
        navigator.push(AppRoute.Terminal)
        navigator.selectTopLevel(AppRoute.Dashboard)
        assertEquals(listOf(AppRoute.Dashboard, AppRoute.Chat, AppRoute.Settings), backStack.toList())

        navigator.selectTopLevel(AppRoute.Workbench)
        assertEquals(listOf(AppRoute.Workbench, AppRoute.Terminal), backStack.toList())

        navigator.selectTopLevel(AppRoute.Workbench)
        assertEquals(listOf(AppRoute.Workbench), backStack.toList())
    }

    @Test
    fun chatDeepLinkDoesNotLeaveAnUnrelatedSectionUnderIt() {
        val backStack = navBackStackOf(AppRoute.Security)
        val navigator = AgentNavigator(backStack)
        navigator.push(AppRoute.Permissions)

        navigator.popToChat()

        assertEquals(listOf(AppRoute.Dashboard, AppRoute.Chat), backStack.toList())
    }

    @Test
    fun backFromASectionRootReturnsToDashboardBeforeLeavingTheApp() {
        val backStack = navBackStackOf(AppRoute.Security)
        val navigator = AgentNavigator(backStack)

        assertTrue(navigator.pop())

        assertEquals(listOf(AppRoute.Dashboard), backStack.toList())
    }

    @Test
    fun sectionStacksRestoreAfterNavigatorRecreation() {
        val firstStack = navBackStackOf(AppRoute.Dashboard)
        val firstNavigator = AgentNavigator(firstStack)
        firstNavigator.push(AppRoute.Chat)
        firstNavigator.push(AppRoute.Settings)
        firstNavigator.selectTopLevel(AppRoute.Workbench)
        firstNavigator.push(AppRoute.Terminal)

        val restoredStack = navBackStackOf(AppRoute.Workbench, AppRoute.Terminal)
        val restoredNavigator = AgentNavigator(restoredStack, firstNavigator.savedSectionStacksJson())
        restoredNavigator.selectTopLevel(AppRoute.Dashboard)

        assertEquals(listOf(AppRoute.Dashboard, AppRoute.Chat, AppRoute.Settings), restoredStack.toList())
    }

    @Test
    fun backStackChangesAreSavedBeforeSwitchingSections() {
        val backStack = navBackStackOf(AppRoute.Dashboard)
        val navigator = AgentNavigator(backStack)
        navigator.selectTopLevel(AppRoute.Workbench)
        navigator.push(AppRoute.Terminal)
        navigator.push(AppRoute.LinuxEnvironment)
        navigator.pop()

        val recreatedNavigator = AgentNavigator(backStack, navigator.savedSectionStacksJson())
        recreatedNavigator.selectTopLevel(AppRoute.Security)
        recreatedNavigator.selectTopLevel(AppRoute.Workbench)

        assertEquals(listOf(AppRoute.Workbench, AppRoute.Terminal), backStack.toList())
    }
}
