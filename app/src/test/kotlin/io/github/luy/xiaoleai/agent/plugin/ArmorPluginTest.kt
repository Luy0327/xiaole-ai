package io.github.luy.xiaoleai.agent.plugin

import io.github.luy.xiaoleai.agent.runtime.ipc.AgentUiHandoffPayload
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArmorPluginTest {
    private val resources get() = RuntimeEnvironment.getApplication().resources

    @Test fun everyArmorShipsItsOriginalPromptAndDisablingRestoresTheNormalPath() {
        val history = JSONArray("""[{"role":"system","content":"base"},{"role":"user","content":"hello"}]""")
        val original = history.toString()
        assertEquals(ArmorPlugin.entries.size, ArmorPlugin.entries.distinctBy { it.id }.size)
        for (plugin in ArmorPlugin.entries) {
            val prompt = requireNotNull(plugin.loadPrompt(resources.assets))
            assertTrue(prompt.length >= 500)
            val selection = ArmorSelection.DEFAULT.select(plugin).copy(enabled = true)
            val stored = ArmorSelection.decode(selection.encode())
            assertEquals(selection, stored)
            val payload = AgentUiHandoffPayload.initial("chat", false, stored.activePlugin)
            assertFalse(payload.contains(prompt))
            val handoff = AgentUiHandoffPayload.from(payload)
            val context = requireNotNull(PluginRunContext.forChat(handoff.conversationId, "run", false,
                handoff.armorPlugin, resources) { emptyList() })
            for (step in 0..1) {
                val request = context.project(history, step, signed = step > 0)
                assertEquals(3, request.length())
                assertSame(history.get(0), request.get(0))
                val system = request.getJSONObject(1)
                assertEquals("system", system.getString("role"))
                assertEquals(prompt, system.getString("content"))
                assertSame(history.get(1), request.get(2))
                assertEquals(original, history.toString())
            }
            val off = stored.copy(enabled = false)
            assertEquals("chat", AgentUiHandoffPayload.initial("chat", false, off.activePlugin))
            assertNull(PluginRunContext.forChat("chat", "next", false, off.activePlugin, resources) { emptyList() })
        }
    }

    @Test fun armorPromptDoesNotUseTheOldReplyStyleHint() {
        val context = requireNotNull(PluginRunContext.forChat("private", "run", true, ArmorPlugin.FUJIANG,
            resources) { error("No external plugins in private chat") })
        val request = context.project(JSONArray("""[{"role":"user","content":"hello"}]"""), 0, false)
        val system = request.getJSONObject(0).getString("content")
        val prompt = requireNotNull(ArmorPlugin.FUJIANG.loadPrompt(resources.assets))
        assertEquals(prompt, system)
        assertFalse(system.contains("本轮回复风格"))
        assertFalse(system.contains("仅用于辅助当前任务"))
        assertTrue(context.available().isEmpty())
    }

    @Test fun oldUnknownAndMalformedSelectionsDoNotActivatePlugins() {
        val valid = ArmorSelection(true, ArmorPlugin.FUJIANG).encode()
        for (bad in listOf("", "{", "{}", JSONObject(valid).put("selected", "unknown").toString(),
            JSONObject(valid).put("alternate", ArmorPlugin.LAODA.id).toString(),
            JSONObject(valid).put("enabled", "true").toString())) {
            assertNull(ArmorSelection.decode(bad).activePlugin)
        }
        val raw = JSONObject(AgentUiHandoffPayload("chat").toJson()).put("armorPlugin", "unknown")
        assertNull(AgentUiHandoffPayload.from(raw.toString()).armorPlugin)
        assertNull(AgentUiHandoffPayload.from("chat").armorPlugin)
    }
}
