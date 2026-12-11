package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DshPluginManifestParserTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val parser = DshPluginManifestParser(supportedNodeMajor = 26)

    @Test
    fun parsesBundleClientAndNodeMetadata() {
        val root = packageRoot(
            JSONObject()
                .put("name", "@xiazhi88/dshgo")
                .put("version", "2.0.5")
                .put("description", "DSH Go")
                .put("main", "lib/index.js")
                .put("engines", JSONObject().put("node", ">=22"))
                .put(
                    "exports",
                    JSONObject().put(
                        "./client",
                        JSONObject().put("default", "./client/client.js"),
                    ),
                )
                .put(
                    "dsh",
                    JSONObject()
                        .put("bundle", JSONObject().put("patch", "./cordis.patch.yml"))
                        .put(
                            "client",
                            JSONObject()
                                .put("platform", "web")
                                .put("inject", org.json.JSONArray().put("@deepseek-ai/dsh-client-ui-slots")),
                        ),
                ),
        )
        File(root, "lib/index.js").apply { parentFile!!.mkdirs(); writeText("export const apply = () => {}") }
        File(root, "client/client.js").apply { parentFile!!.mkdirs(); writeText("export default {}") }
        File(root, "cordis.patch.yml").writeText("[]")

        val manifest = parser.parse(root)

        assertEquals("@xiazhi88/dshgo", manifest.name)
        assertEquals("2.0.5", manifest.version)
        assertEquals(listOf("cordis.patch.yml"), manifest.bundle!!.patchFiles)
        assertEquals("web", manifest.client!!.platform)
        assertEquals(listOf("@deepseek-ai/dsh-client-ui-slots"), manifest.client.inject)
        assertEquals("client/client.js", manifest.client.entry)
        assertEquals(">=22", manifest.nodeRequirement)
    }

    @Test
    fun acceptsPatchArrayAndDirectClientExport() {
        val root = packageRoot(
            JSONObject()
                .put("name", "example-plugin")
                .put("version", "1.0.0")
                .put("main", "index.js")
                .put("exports", JSONObject().put("./client", "client.js"))
                .put(
                    "dsh",
                    JSONObject()
                        .put(
                            "bundle",
                            JSONObject().put(
                                "patch",
                                org.json.JSONArray().put("one.yml").put("two.yml"),
                            ),
                        )
                        .put("client", JSONObject().put("platform", "web")),
                ),
        )
        File(root, "index.js").writeText("export const apply = () => {}")
        File(root, "client.js").writeText("export default {}")
        File(root, "one.yml").writeText("[]")
        File(root, "two.yml").writeText("[]")

        val manifest = parser.parse(root)

        assertEquals(listOf("one.yml", "two.yml"), manifest.bundle!!.patchFiles)
        assertEquals("client.js", manifest.client!!.entry)
    }

    @Test
    fun rejectsPackageWithoutDshDeclaration() {
        val root = packageRoot(
            JSONObject()
                .put("name", "not-a-dsh-plugin")
                .put("version", "1.0.0")
                .put("main", "index.js"),
        )
        File(root, "index.js").writeText("export {}")

        val failure = assertThrows(DshPluginManifestException::class.java) {
            parser.parse(root)
        }

        assertEquals(DshPluginManifestErrorCode.MISSING_DSH_DECLARATION, failure.code)
    }

    @Test
    fun rejectsManifestPathsThatEscapePackageRoot() {
        val root = packageRoot(
            JSONObject()
                .put("name", "unsafe-plugin")
                .put("version", "1.0.0")
                .put("main", "../outside.js")
                .put("dsh", JSONObject().put("bundle", JSONObject().put("patch", "./patch.yml"))),
        )
        File(root, "patch.yml").writeText("[]")

        val failure = assertThrows(DshPluginManifestException::class.java) {
            parser.parse(root)
        }

        assertEquals(DshPluginManifestErrorCode.UNSAFE_PATH, failure.code)
    }

    @Test
    fun rejectsMissingBundlePatchAndClientEntry() {
        val root = packageRoot(
            JSONObject()
                .put("name", "incomplete-plugin")
                .put("version", "1.0.0")
                .put("main", "index.js")
                .put(
                    "dsh",
                    JSONObject()
                        .put("bundle", JSONObject().put("patch", "missing.yml"))
                        .put("client", JSONObject().put("platform", "web")),
                ),
        )
        File(root, "index.js").writeText("export {}")

        val failure = assertThrows(DshPluginManifestException::class.java) {
            parser.parse(root)
        }

        assertEquals(DshPluginManifestErrorCode.ENTRY_NOT_FOUND, failure.code)
    }

    @Test
    fun rejectsNodeRequirementThatCurrentRuntimeCannotSatisfy() {
        val root = packageRoot(
            JSONObject()
                .put("name", "old-plugin")
                .put("version", "1.0.0")
                .put("main", "index.js")
                .put("engines", JSONObject().put("node", "<18"))
                .put("dsh", JSONObject().put("bundle", JSONObject().put("patch", "patch.yml"))),
        )
        File(root, "index.js").writeText("export {}")
        File(root, "patch.yml").writeText("[]")

        val failure = assertThrows(DshPluginManifestException::class.java) {
            parser.parse(root)
        }

        assertEquals(DshPluginManifestErrorCode.UNSUPPORTED_NODE_ENGINE, failure.code)
        assertTrue(failure.message!!.contains("<18"))
    }

    private fun packageRoot(manifest: JSONObject): File {
        val root = temporary.newFolder("package")
        File(root, "package.json").writeText(manifest.toString())
        return root
    }
}
