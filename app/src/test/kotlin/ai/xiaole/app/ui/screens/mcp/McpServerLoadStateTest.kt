package ai.xiaole.app.ui.screens.mcp

import ai.xiaole.app.data.model.McpServerSetting
import org.junit.Assert.assertEquals
import org.junit.Test

class McpServerLoadStateTest {
    @Test
    fun detailLoadingIsDistinctFromMissingAndUnavailable() {
        assertEquals(McpServerDetailState.Loading, resolveMcpServerDetail(McpServerListState.Loading, "server"))
        assertEquals(McpServerDetailState.Unavailable, resolveMcpServerDetail(McpServerListState.Unavailable, "server"))
        assertEquals(McpServerDetailState.Missing, resolveMcpServerDetail(McpServerListState.Ready(emptyList()), "server"))
    }

    @Test
    fun detailSelectsServerFromLoadedRepositorySnapshot() {
        val server = McpServerSetting(id = "server", name = "Search", url = "https://example.test/mcp")
        assertEquals(
            McpServerDetailState.Ready(server),
            resolveMcpServerDetail(McpServerListState.Ready(listOf(server)), "server"),
        )
    }
}
