package ai.xiaole.app.agent.model.catalog

import ai.xiaole.app.agent.companion.content.CompanionToolCatalog
import ai.xiaole.app.agent.companion.device.CompanionDeviceContextCatalog
import ai.xiaole.app.agent.companion.creative.CreativeToolCatalog
import ai.xiaole.app.agent.companion.screen.CompanionScreenToolCatalog
import ai.xiaole.app.agent.companion.together.CompanionTogetherToolCatalog
import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.config.Prefs
import org.json.JSONArray

/** 声明模型可见的工具及其 JSON Schema；不包含任何执行逻辑。 */
internal object AgentToolCatalog {
    fun build(
        terminalTools: Boolean,
        browserTools: Boolean,
        deviceDirectTools: Boolean = true,
        deviceSensitiveReadTools: Boolean = false,
        deviceSensitiveActionTools: Boolean = false,
        skillGitHubDiscovery: Boolean = false,
        skillGitHubInstall: Boolean = false,
        memoryTools: Boolean = false,
        structuredMemoryTools: Boolean = false,
        companionTools: Boolean = false,
        memoryWritable: Boolean = true,
        capabilities: AgentToolCapabilities = AgentToolCapabilities(rootAvailable = true),
        localWebSearch: Boolean = true,
        disabledTools: Set<String> = emptySet(),
    ): JSONArray =
        capabilities.project(JSONArray().also { tools ->
            AgentContextAppToolCatalog.appendTo(tools)
            AgentPlanToolCatalog.appendTo(tools)
            AgentGestureToolCatalog.appendTo(tools)
            AgentTextSystemToolCatalog.appendTo(tools)
            AgentDeviceToolCatalog.appendTo(
                tools,
                directTools = deviceDirectTools,
                sensitiveReadTools = deviceSensitiveReadTools,
                sensitiveActionTools = deviceSensitiveActionTools,
            )
            if (browserTools) {
                AgentWebToolCatalog.appendTo(tools, includeSearch = localWebSearch)
                AgentBrowserToolCatalog.appendTo(tools)
            }
            AgentSkillToolCatalog.appendTo(
                tools,
                githubDiscovery = skillGitHubDiscovery,
                githubInstall = skillGitHubInstall,
            )
            if (memoryTools) AgentMemoryToolCatalog.appendTo(tools, writable = memoryWritable)
            if (structuredMemoryTools) StructuredMemoryToolCatalog.appendTo(tools, writable = memoryWritable)
            if (companionTools) {
                CompanionToolCatalog.appendTo(tools)
                CreativeToolCatalog.appendTo(tools)
                CompanionTogetherToolCatalog.appendTo(tools)
                CompanionScreenToolCatalog.appendTo(tools)
                CompanionDeviceContextCatalog.appendTo(tools)
            }
            if (terminalTools) {
                AgentFileVisionToolCatalog.appendTo(tools)
                AgentTerminalToolCatalog.appendTo(tools)
                AgentFileToolCatalog.appendTo(tools)
            }
        }).let { projected ->
            if (disabledTools.isEmpty()) {
                projected
            } else {
                JSONArray().also { filtered ->
                    for (index in 0 until projected.length()) {
                        val tool = projected.getJSONObject(index)
                        val name = tool.getJSONObject("function").getString("name")
                        if (Prefs.isToolEnabledInSet(name, disabledTools)) {
                            filtered.put(tool)
                        }
                    }
                }
            }
        }

    const val SKILL_LIST_CURATED = "skills_list_curated"
    const val SKILL_INSPECT_GITHUB = "skills_inspect_github"
    const val SKILL_INSTALL_FROM_GITHUB = "skills_install_from_github"

    /** GitHub 技能发现：任一发现工具未被单工具开关禁用即暴露发现工具组（组内再由禁用集合逐个过滤）。 */
    fun gitHubSkillDiscoveryEnabled(disabledTools: Set<String>): Boolean =
        Prefs.isToolEnabledInSet(SKILL_LIST_CURATED, disabledTools) ||
            Prefs.isToolEnabledInSet(SKILL_INSPECT_GITHUB, disabledTools)

    /** GitHub 技能安装：安装路径必须来自 inspect，因此要求安装与查看两个开关同时开启。 */
    fun gitHubSkillInstallEnabled(disabledTools: Set<String>): Boolean =
        Prefs.isToolEnabledInSet(SKILL_INSTALL_FROM_GITHUB, disabledTools) &&
            Prefs.isToolEnabledInSet(SKILL_INSPECT_GITHUB, disabledTools)
}
