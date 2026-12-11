package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DshPluginProfileManifestEditorTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun togglesBundleWithoutChangingDependencies() {
        val profile = temporary.newFolder("profile")
        File(profile, "package.json").writeText(
            JSONObject()
                .put("name", "xiaole-dsh-web")
                .put("dependencies", JSONObject().put("@example/plugin", "1.0.0"))
                .put(
                    "dsh",
                    JSONObject().put(
                        "profile",
                        JSONObject().put(
                            "bundles",
                            JSONArray().put("@example/plugin").put("@example/other"),
                        ),
                    ),
                )
                .toString(),
        )
        val editor = DshPluginProfileManifestEditor()

        assertTrue(editor.setBundleEnabled(profile, "@example/plugin", false))
        assertTrue(editor.setBundleEnabled(profile, "@example/plugin", true))
        assertFalse(editor.setBundleEnabled(profile, "@example/plugin", true))

        val json = JSONObject(File(profile, "package.json").readText())
        assertEquals("1.0.0", json.getJSONObject("dependencies").getString("@example/plugin"))
        assertEquals(
            listOf("@example/other", "@example/plugin"),
            json.getJSONObject("dsh").getJSONObject("profile").getJSONArray("bundles").toList(),
        )
    }

    @Test
    fun createsProfileBundleListWhenEnablingNewPackage() {
        val profile = temporary.newFolder("profile")
        File(profile, "package.json").writeText(JSONObject().put("name", "xiaole-dsh").toString())

        DshPluginProfileManifestEditor().setBundleEnabled(profile, "@example/plugin", true)

        val bundles = JSONObject(File(profile, "package.json").readText())
            .getJSONObject("dsh")
            .getJSONObject("profile")
            .getJSONArray("bundles")
        assertEquals(listOf("@example/plugin"), bundles.toList())
    }

    private fun JSONArray.toList(): List<String> = buildList {
        for (index in 0 until length()) add(getString(index))
    }
}
