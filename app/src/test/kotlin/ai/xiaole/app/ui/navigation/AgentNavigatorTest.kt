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

    @Test
    fun recreatedActiveStackWinsOverStaleSavedEntryOnSwitchBack() {
        // 活跃栈与保存映射不同步：保存映射里 Workbench 是旧条目 [Workbench, Terminal]，
        // 而活跃栈已继续长出 LinuxEnvironment。重建后切走再切回，应以切换瞬间的活跃栈为准。
        val backStack = navBackStackOf(AppRoute.Dashboard)
        val navigator = AgentNavigator(backStack)
        navigator.selectTopLevel(AppRoute.Workbench)
        navigator.push(AppRoute.Terminal)
        navigator.selectTopLevel(AppRoute.Dashboard) // 保存映射记入 [Workbench, Terminal]
        navigator.selectTopLevel(AppRoute.Workbench) // 恢复后继续长栈
        navigator.push(AppRoute.LinuxEnvironment)

        val restoredStack = navBackStackOf(AppRoute.Workbench, AppRoute.Terminal, AppRoute.LinuxEnvironment)
        val recreated = AgentNavigator(restoredStack, navigator.savedSectionStacksJson())
        recreated.selectTopLevel(AppRoute.Dashboard)
        recreated.selectTopLevel(AppRoute.Workbench)

        assertEquals(
            listOf(AppRoute.Workbench, AppRoute.Terminal, AppRoute.LinuxEnvironment),
            restoredStack.toList(),
        )
    }
}
