package ai.xiaole.app.agent.plugin.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DshPluginCommandPlanTest {
    @Test
    fun installPlanQuotesProfileHomeAndSource() {
        val plan = DshPluginCommandBuilder.install(
            profileName = "web",
            dshHomePath = "/workspace/dsh home",
            profileDirectoryPath = "/workspace/dsh home/profiles/web",
            source = "github:example/plugin;touch /unexpected",
        )

        assertEquals(DshPluginOperation.INSTALL, plan.operation)
        assertTrue(plan.command.contains("DSH_HOME='/workspace/dsh home'"))
        assertTrue(plan.command.contains("cd '/workspace/dsh home/profiles/web'"))
        assertTrue(plan.command.contains("'github:example/plugin;touch /unexpected'"))
        assertTrue(plan.command.contains("dsh plugin --profile 'web' add"))
    }

    @Test
    fun removeAndStartPlansUseDshProfileContract() {
        val remove = DshPluginCommandBuilder.remove(
            profileName = "web",
            dshHomePath = "/workspace/.dsh",
            profileDirectoryPath = "/workspace/.dsh/profiles/web",
            packageName = "@example/plugin",
        )
        val start = DshPluginCommandBuilder.start(
            profileName = "web",
            dshHomePath = "/workspace/.dsh",
            profileDirectoryPath = "/workspace/.dsh/profiles/web",
        )

        assertEquals("dsh plugin --profile 'web' remove '@example/plugin'", remove.command.substringAfter("&& cd '/workspace/.dsh/profiles/web' && "))
        assertTrue(start.command.endsWith("exec 'dsh' --profile 'web'"))
    }
}
