package io.github.luy.xiaoleai.data.library

import io.github.luy.xiaoleai.data.model.McpAuthorizationType
import io.github.luy.xiaoleai.data.model.McpStdioConfig
import io.github.luy.xiaoleai.data.model.McpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class CommunityMcpAdapterTest {
    @Test
    fun remoteConfigurationBecomesDisabledPendingServerWithDeclaredToolScope() {
        val server = CommunityMcpAdapter.toPendingServer(
            manifest(
                transport = "http",
                url = "https://example.com/mcp",
                toolScope = listOf("search", "lookup"),
            ),
        )

        assertFalse(server.enabled)
        assertEquals("Community MCP", server.name)
        assertEquals("https://example.com/mcp", server.url)
        assertEquals(McpTransport.HTTP, server.transport)
        assertEquals(setOf("search", "lookup"), server.enabledToolNames)
        assertEquals(McpAuthorizationType.NONE, server.authorizationType)
        assertNull(server.stdio)
    }

    @Test
    fun stdioConfigurationIsStoredWithoutStartingItsCommand() {
        val server = CommunityMcpAdapter.toPendingServer(
            manifest(
                transport = "stdio",
                command = "uvx",
                args = listOf("sample-mcp"),
                toolScope = listOf("read_document"),
            ),
        )

        assertFalse(server.enabled)
        assertEquals(McpTransport.STDIO, server.transport)
        assertEquals(
            McpStdioConfig(command = "uvx", args = listOf("sample-mcp")),
            server.stdio,
        )
        assertEquals(setOf("read_document"), server.enabledToolNames)
    }

    private fun manifest(
        transport: String,
        toolScope: List<String>,
        url: String? = null,
        command: String? = null,
        args: List<String> = emptyList(),
    ): CommunityItemManifest = CommunityItemManifest(
        id = "community-mcp",
        kind = CommunityItemKind.Mcp.wireValue,
        title = "Community MCP",
        summary = "A community MCP server",
        version = "1.0.0",
        author = CommunityAuthor(name = "Author"),
        license = "MIT",
        artifacts = listOf(
            CommunityArtifact(
                url = "https://example.com/config.json",
                size = 1,
                sha256 = "a".repeat(64),
                mediaType = "application/json",
            ),
        ),
        source = CommunitySource(repository = "owner/community", commit = "deadbeef"),
        content = buildJsonObject {
            put("transport", transport)
            url?.let { put("url", it) }
            command?.let { put("command", it) }
            putJsonArray("args") { args.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("tool_scope") { toolScope.forEach { add(JsonPrimitive(it)) } }
        },
    )
}
