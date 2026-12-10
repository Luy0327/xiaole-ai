package ai.xiaole.app.ui.screens.mcp

import ai.xiaole.app.data.model.McpServerSetting

internal sealed interface McpServerListState {
    data object Loading : McpServerListState
    data class Ready(val servers: List<McpServerSetting>) : McpServerListState
    data object Unavailable : McpServerListState
}

internal sealed interface McpServerDetailState {
    data object Loading : McpServerDetailState
    data object Missing : McpServerDetailState
    data object Unavailable : McpServerDetailState
    data class Ready(val server: McpServerSetting) : McpServerDetailState
}

internal fun resolveMcpServerDetail(state: McpServerListState, serverId: String): McpServerDetailState = when (state) {
    McpServerListState.Loading -> McpServerDetailState.Loading
    McpServerListState.Unavailable -> McpServerDetailState.Unavailable
    is McpServerListState.Ready -> state.servers.firstOrNull { it.id == serverId }
        ?.let(McpServerDetailState::Ready)
        ?: McpServerDetailState.Missing
}
