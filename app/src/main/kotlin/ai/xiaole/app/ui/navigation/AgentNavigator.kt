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
