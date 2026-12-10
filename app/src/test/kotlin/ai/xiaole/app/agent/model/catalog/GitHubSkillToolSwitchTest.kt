package ai.xiaole.app.agent.model.catalog

import org.json.JSONArray
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** §7.10 回归：GitHub 技能发现与安装受单工具开关约束，不再由客户端硬编码开启。 */
class GitHubSkillToolSwitchTest {
    private val list = AgentToolCatalog.SKILL_LIST_CURATED
    private val inspect = AgentToolCatalog.SKILL_INSPECT_GITHUB
    private val install = AgentToolCatalog.SKILL_INSTALL_FROM_GITHUB

    @Test
    fun `no disabled tools exposes discovery and install`() {
        assertTrue(AgentToolCatalog.gitHubSkillDiscoveryEnabled(emptySet()))
        assertTrue(AgentToolCatalog.gitHubSkillInstallEnabled(emptySet()))
        val names = build(emptySet())
        assertTrue(list in names && inspect in names && install in names)
    }

    @Test
    fun `disabling install hides only install`() {
        val disabled = setOf(install)
        assertTrue(AgentToolCatalog.gitHubSkillDiscoveryEnabled(disabled))
        assertFalse(AgentToolCatalog.gitHubSkillInstallEnabled(disabled))
        val names = build(disabled)
        assertTrue(list in names && inspect in names)
        assertFalse(install in names)
    }

    @Test
    fun `disabling inspect also blocks install because install paths come from inspect`() {
        val disabled = setOf(inspect)
        assertFalse(AgentToolCatalog.gitHubSkillInstallEnabled(disabled))
        val names = build(disabled)
        assertTrue(list in names)
        assertFalse(inspect in names)
        assertFalse(install in names)
    }

    @Test
    fun `disabling all three hides every GitHub skill tool`() {
        val disabled = setOf(list, inspect, install)
        assertFalse(AgentToolCatalog.gitHubSkillDiscoveryEnabled(disabled))
        assertFalse(AgentToolCatalog.gitHubSkillInstallEnabled(disabled))
        val names = build(disabled)
        assertFalse(list in names || inspect in names || install in names)
        assertTrue("skills_list" in names)
    }

    private fun build(disabled: Set<String>): Set<String> = AgentToolCatalog.build(
        terminalTools = false,
        browserTools = false,
        skillGitHubDiscovery = AgentToolCatalog.gitHubSkillDiscoveryEnabled(disabled),
        skillGitHubInstall = AgentToolCatalog.gitHubSkillInstallEnabled(disabled),
        disabledTools = disabled,
    ).toolNames()

    private fun JSONArray.toolNames(): Set<String> =
        (0 until length()).mapTo(mutableSetOf()) { index ->
            getJSONObject(index).getJSONObject("function").getString("name")
        }
}
