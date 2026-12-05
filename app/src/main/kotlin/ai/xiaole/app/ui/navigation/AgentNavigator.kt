package ai.xiaole.app.ui.navigation

import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AgentNavigator(
    val backStack: NavBackStack,
    savedStacks: String = "",
    private val onSavedStacksChanged: (String) -> Unit = {},
) {
    private val sectionBackStacks = decodeSectionStacks(savedStacks)

    fun push(route: AppRoute) {
        if (route !in backStack) {
            backStack.add(route)
        }
        saveSectionStacks()
    }

    /**
     * 深链落位（WP5 条目 51）：把深链目标落进其所属栏的返回栈
     * （该栏栈重建为 `[root, ..., route]`，其余栏的保存栈不动）。
     */
    fun onDeepLink(route: AppRoute) {
        val root = route.topLevelRoot
        // 落位后当前栈 = 目标栏栈；先把当前栏栈存好
        (backStack.firstOrNull() as? AppRoute)?.let { current ->
            if (current != root) sectionBackStacks[current] = backStack.map { it as AppRoute }
        }
        // 深链直达语义：栈 = [root, route]（不把旧历史垫在目标之下；根深链则 [root]）
        val landed = if (route == root) listOf(root) else listOf(root, route)
        sectionBackStacks[root] = landed
        backStack.clear()
        backStack.addAll(landed)
        saveSectionStacks()
    }

    fun selectTopLevel(route: AppRoute) {
        require(route.isTopLevel) { "Only top-level routes can be selected" }
        val current = backStack.firstOrNull() as? AppRoute ?: return
        if (current == route) {
            while (backStack.size > 1) backStack.removeLastOrNull()
            saveSectionStacks()
            return
        }
        sectionBackStacks[current] = backStack.map { it as AppRoute }
        val restored = sectionBackStacks[route] ?: listOf(route)
        backStack.clear()
        backStack.addAll(restored)
        saveSectionStacks()
    }

    fun replace(route: AppRoute) {
        val existingIndex = backStack.indexOf(route)
        if (existingIndex >= 0) {
            while (backStack.lastIndex > existingIndex) {
                backStack.removeLastOrNull()
            }
            return
        }

        if (backStack.isNotEmpty()) {
            backStack[backStack.lastIndex] = route
        } else {
            backStack.add(route)
        }
        saveSectionStacks()
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) {
            val current = backStack.firstOrNull() as? AppRoute ?: return false
            if (current == AppRoute.Dashboard) return false
            backStack.clear()
            backStack.add(AppRoute.Dashboard)
            saveSectionStacks()
            return true
        }
        backStack.removeLastOrNull()
        saveSectionStacks()
        return true
    }

    fun popToChat() {
        sectionBackStacks[AppRoute.Dashboard] = listOf(AppRoute.Dashboard, AppRoute.Chat)
        backStack.clear()
        backStack.add(AppRoute.Dashboard)
        backStack.add(AppRoute.Chat)
        saveSectionStacks()
    }

    fun popToDashboard() {
        sectionBackStacks[AppRoute.Dashboard] = listOf(AppRoute.Dashboard)
        backStack.clear()
        backStack.add(AppRoute.Dashboard)
        saveSectionStacks()
    }

    fun current(): NavKey? = backStack.lastOrNull()

    fun savedSectionStacksJson(): String = Json.encodeToString(
        sectionBackStacks.map { (route, stack) -> SavedSectionStack(route, stack) },
    )

    private fun saveSectionStacks() {
        // 同步保存映射（WP5 条目 51）：任何栈变更都把当前栏的活跃栈实时写入映射，
        // 重建时活跃栈与保存映射一致（snapshotFlow 调用方亦以此持久化）。
        (backStack.firstOrNull() as? AppRoute)?.let { current ->
            sectionBackStacks[current] = backStack.map { it as AppRoute }
        }
        onSavedStacksChanged(savedSectionStacksJson())
    }

    private fun decodeSectionStacks(json: String): MutableMap<AppRoute, List<AppRoute>> =
        runCatching { Json.decodeFromString<List<SavedSectionStack>>(json) }
            .getOrDefault(emptyList())
            .associate { it.root to it.routes }
            .toMutableMap()
}

@Serializable
private data class SavedSectionStack(
    val root: AppRoute,
    val routes: List<AppRoute>,
)

val AppRoute.isTopLevel: Boolean
    get() = this in setOf(
        AppRoute.Dashboard,
        AppRoute.Workbench,
        AppRoute.ToolCatalog,
        AppRoute.Security,
        AppRoute.Profile,
    )

/**
 * 路由的所属栏根（WP5 条目 51 深链落位用）：顶层路由即自身；详情/下钻页按
 * 语义归栏（TaskDetail/TaskReport 归 Dashboard 任务域）；未识别的归 Dashboard。
 */
val AppRoute.topLevelRoot: AppRoute
    get() = when {
        isTopLevel -> this
        this is AppRoute.TaskDetail || this is AppRoute.TaskReport -> AppRoute.Dashboard
        this is AppRoute.ScheduledTasks || this is AppRoute.ScheduledTaskEditor -> AppRoute.Dashboard
        else -> AppRoute.Dashboard
    }
