package ai.xiaole.app.ui.navigation

import androidx.compose.runtime.snapshots.Snapshot
import top.yukonga.miuix.kmp.nav.core.NavBackStack

class AgentNavigator(private val backStack: NavBackStack) {
    fun push(route: AppRoute) {
        if (route !in backStack) backStack.add(route)
    }

    fun replace(route: AppRoute) {
        if (backStack.isEmpty()) {
            Snapshot.withMutableSnapshot {
                backStack.add(AppRoute.Chat)
                push(route)
            }
            return
        }
        val existingIndex = backStack.indexOf(route)
        when {
            existingIndex >= 0 -> backStack.subList(existingIndex + 1, backStack.size).clear()
            backStack.size == 1 -> push(route)
            else -> backStack[backStack.lastIndex] = route
        }
    }

    fun pop(): Boolean {
        if (backStack.size == 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun popToChat() {
        when {
            backStack.isEmpty() -> backStack.add(AppRoute.Chat)
            backStack.firstOrNull() != AppRoute.Chat -> {
                backStack.clear()
                backStack.add(AppRoute.Chat)
            }
            backStack.size > 1 -> backStack.subList(1, backStack.size).clear()
        }
    }

    fun onDeepLink(route: AppRoute) {
        Snapshot.withMutableSnapshot {
            popToChat()
            push(route)
        }
    }

    fun current(): AppRoute = backStack.last() as AppRoute
}
