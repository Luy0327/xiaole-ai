package io.github.luy.xiaoleai.data.library

import io.github.luy.xiaoleai.data.model.McpAuthorizationType
import io.github.luy.xiaoleai.data.model.McpServerSetting
import io.github.luy.xiaoleai.data.model.McpStdioConfig
import io.github.luy.xiaoleai.data.model.McpTransport
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal object CommunityMcpAdapter {
    fun toPendingServer(manifest: CommunityItemManifest): McpServerSetting {
        require(manifest.itemKind == CommunityItemKind.Mcp) { "社区条目不是 MCP 配置" }
        val issues = CommunityCatalogManifestParser.validateItem(manifest)
        if (issues.isNotEmpty()) throw CommunityCatalogFormatException(issues)
        require(manifest.content["env"] == null) { "社区 MCP 配置不能包含环境变量" }

        val transport = requireNotNull(manifest.content.string("transport"))
        val toolScope = manifest.content.stringList("tool_scope")
        val stdio = if (transport == McpTransport.STDIO) {
            McpStdioConfig(
                command = requireNotNull(manifest.content.string("command")),
                args = manifest.content.stringList("args"),
                workingDirectory = manifest.content.string("working_directory").orEmpty(),
            )
        } else {
            null
        }

        return McpServerSetting(
            id = "",
            name = manifest.title,
            url = manifest.content.string("url").orEmpty(),
            enabled = false,
            authorizationType = McpAuthorizationType.NONE,
            enabledToolNames = toolScope.toSet(),
            transport = transport,
            stdio = stdio,
        )
    }

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.stringList(name: String): List<String> {
        val values = this[name] as? JsonArray ?: return emptyList()
        require(values.all { value -> value is JsonPrimitive && value.isString }) {
            "社区 MCP 配置中的 $name 必须是字符串列表"
        }
        return values.map { (it as JsonPrimitive).content }
    }
}
