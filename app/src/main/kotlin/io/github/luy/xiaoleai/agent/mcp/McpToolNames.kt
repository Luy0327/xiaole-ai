package io.github.luy.xiaoleai.agent.mcp

/** MCP 权限、敏感结果和子代理过滤共用，内置目录入口沿用相同许可。 */
internal fun isMcpToolName(name: String): Boolean =
    name.startsWith("mcp_") || name == ReaMcpCatalog.SEARCH || name == ReaMcpCatalog.CALL
