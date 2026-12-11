package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DshPluginProfileStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun installedPluginsSurviveStoreRecreation() {
        val root = temporary.newFolder("dsh")
        val manifest = DshPluginManifest(
            packageRoot = temporary.newFolder("plugin"),
            name = "@example/plugin",
            version = "1.2.3",
            description = "Example",
            main = "index.js",
            nodeRequirement = ">=22",
            bundle = DshPluginBundleDeclaration(listOf("cordis.patch.yml")),
            client = null,
        )

        DshPluginProfileStore(root).recordInstalled("web", manifest, "npm:@example/plugin@1.2.3")

        val reloaded = DshPluginProfileStore(root).listInstalled("web")

        assertEquals(1, reloaded.size)
        assertEquals("@example/plugin", reloaded.single().name)
        assertEquals("1.2.3", reloaded.single().version)
        assertEquals("npm:@example/plugin@1.2.3", reloaded.single().source)
        assertTrue(reloaded.single().enabled)
        assertTrue(reloaded.single().hasBundle)
        assertFalse(reloaded.single().hasClient)
        assertEquals("Example", reloaded.single().description)
        assertEquals(">=22", reloaded.single().nodeRequirement)
        assertEquals(listOf("cordis.patch.yml"), reloaded.single().bundleFiles)
    }

    @Test
    fun enableDisableAndRemoveOnlyChangeSelectedPlugin() {
        val root = temporary.newFolder("dsh")
        val store = DshPluginProfileStore(root)
        val first = manifest("@example/first", "1.0.0", hasClient = true)
        val second = manifest("@example/second", "2.0.0", hasClient = true)
        store.recordInstalled("web", first, "first")
        store.recordInstalled("web", second, "second")

        store.setEnabled("web", "@example/first", false)
        store.remove("web", "@example/second")

        val remaining = store.listInstalled("web")
        assertEquals(listOf("@example/first"), remaining.map { it.name })
        assertFalse(remaining.single().enabled)
    }

    @Test
    fun profileDirectoryIsPrivateAndStable() {
        val root = temporary.newFolder("dsh")
        val store = DshPluginProfileStore(root)

        val first = store.profileDirectory("web")
        val second = store.profileDirectory("web")

        assertEquals(first, second)
        assertTrue(first.path.startsWith(root.canonicalPath + File.separator))
        assertTrue(first.isDirectory)
    }

    @Test(expected = DshPluginProfileException::class)
    fun rejectsUnsafeProfileNames() {
        DshPluginProfileStore(temporary.newFolder("dsh")).profileDirectory("../escape")
    }

    private fun manifest(name: String, version: String, hasClient: Boolean): DshPluginManifest =
        DshPluginManifest(
            packageRoot = temporary.newFolder(name.replace('/', '-')),
            name = name,
            version = version,
            description = "",
            main = "index.js",
            nodeRequirement = null,
            bundle = null,
            client = if (hasClient) DshPluginClientDeclaration("web", emptyList(), "client.js") else null,
        )
}
