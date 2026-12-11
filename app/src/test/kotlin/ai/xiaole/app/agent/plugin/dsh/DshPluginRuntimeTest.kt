package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DshPluginRuntimeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun successfulInstallRecordsPluginAndFailedInstallDoesNot() = runBlocking {
        val executor = FakeExecutor()
        val store = DshPluginProfileStore(temporary.newFolder("dsh"))
        val runtime = DshPluginRuntime(store, executor, dshHomePath = "/workspace/.dsh")
        val manifest = manifest("@example/plugin", "1.0.0")

        val success = runtime.install("web", "@example/plugin@1.0.0", manifest)
        executor.nextResult = DshPluginCommandResult(1, "", "failed")
        val failure = runtime.install("web", "@example/other@1.0.0", manifest("@example/other", "1.0.0"))

        assertTrue(success.ok)
        assertFalse(failure.ok)
        assertEquals(listOf("@example/plugin"), store.listInstalled("web").map { it.name })
        assertEquals(DshPluginOperation.INSTALL, executor.plans[0].operation)
        assertEquals("@example/plugin@1.0.0", executor.plans[0].command.substringAfter(" add '").substringBefore("' -w"))
    }

    @Test
    fun enableAndDisableUpdateDshBundleAndRegistry() {
        val profile = temporary.newFolder("profile")
        File(profile, "package.json").writeText("{\"name\":\"web\",\"dsh\":{\"profile\":{\"bundles\":[]}}}")
        val root = temporary.newFolder("dsh")
        val store = DshPluginProfileStore(root)
        val runtime = DshPluginRuntime(
            store = store,
            executor = FakeExecutor(),
            dshHomePath = root.absolutePath,
            profileDirectoryOverride = { profile },
        )
        store.recordInstalled("web", manifest("@example/plugin", "1.0.0"), "source")

        assertTrue(runtime.setEnabled("web", "@example/plugin", true).ok)
        assertTrue(runtime.setEnabled("web", "@example/plugin", false).ok)
        assertFalse(store.listInstalled("web").single().enabled)
        assertTrue(JSONObjectFile(profile).getJSONObject("dsh").getJSONObject("profile").getJSONArray("bundles").length() == 0)
    }

    @Test
    fun startReturnsManagedProcess() {
        val executor = FakeExecutor()
        val runtime = DshPluginRuntime(
            store = DshPluginProfileStore(temporary.newFolder("dsh")),
            executor = executor,
            dshHomePath = "/workspace/.dsh",
        )

        val process = runtime.start("web")

        assertNotNull(process)
        assertEquals(DshPluginOperation.START, executor.plans.single().operation)
    }

    private fun manifest(name: String, version: String): DshPluginManifest =
        DshPluginManifest(
            packageRoot = temporary.newFolder(name.replace('/', '-')),
            name = name,
            version = version,
            description = "",
            main = "index.js",
            nodeRequirement = ">=22",
            bundle = DshPluginBundleDeclaration(listOf("cordis.patch.yml")),
            client = null,
        )

    private fun JSONObjectFile(profile: File): org.json.JSONObject =
        org.json.JSONObject(File(profile, "package.json").readText())

    private class FakeExecutor : DshPluginCommandExecutor {
        val plans = mutableListOf<DshPluginCommandPlan>()
        var nextResult = DshPluginCommandResult(0, "ok", "")

        override suspend fun execute(plan: DshPluginCommandPlan): DshPluginCommandResult {
            plans += plan
            return nextResult
        }

        override fun start(plan: DshPluginCommandPlan): DshPluginProcessHandle {
            plans += plan
            return object : DshPluginProcessHandle {
                override val isAlive: Boolean = true
                override fun stop() = Unit
            }
        }
    }
}
