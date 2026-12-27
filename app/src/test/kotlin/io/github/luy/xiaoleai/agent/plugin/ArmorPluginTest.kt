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

class ArmorPluginTest {
    @Test fun switchingPresetsAddsOnlyOneStyleMessageAndLeavesExistingPromptsUntouched() {
        val source = JSONArray("""[
            {"role":"system","content":"App instructions"},
            {"role":"system","content":"Call me Captain. Speak as Mira."},
            {"role":"system","content":"Additional user instructions"},
            {"role":"user","_eta_message_id":"u1","content":"Give me a summary."},
            {"role":"assistant","tool_calls":[{"id":"example"}]},
            {"role":"tool","tool_call_id":"example","content":"Result"},
            {"role":"system","content":"Role card's post-history instructions"}
        ]""")
        val before = source.toString()
        val observedStyles = mutableSetOf<String>()
        for (plugin in ArmorPlugin.entries) {
            val selection = ArmorSelection.DEFAULT.select(plugin).copy(enabled = true)
            val stored = ArmorSelection.decode(selection.encode())
            assertEquals(selection, stored)
            val payload = AgentUiHandoffPayload.initial("chat", false, stored.activePlugin)
            assertEquals(plugin.id, JSONObject(payload).getString("armorPlugin"))
            assertFalse(payload.contains(plugin.replyGuidance))
            val handoff = AgentUiHandoffPayload.from(payload)
            val context = requireNotNull(PluginRunContext.forChat(handoff.conversationId, "run", false,
                handoff.armorPlugin) { emptyList() })
            for (step in 0..1) {
                val request = context.project(source, step, signed = step > 0)
                assertEquals(source.length() + 1, request.length())
                for (i in 0 until source.length()) {
                    assertSame(source.get(i), request.get(if (i < 3) i else i + 1))
                }
                val preset = request.getJSONObject(3)
                assertEquals("system", preset.getString("role"))
                assertEquals(plugin.replyGuidance, preset.getString("content"))
                assertEquals(before, source.toString())
                observedStyles += preset.getString("content")
            }
            val off = stored.copy(enabled = false)
            assertEquals("chat", AgentUiHandoffPayload.initial("chat", false, off.activePlugin))
            assertNull(PluginRunContext.forChat("chat", "next", false, off.activePlugin) { emptyList() })
        }
        assertEquals(ArmorPlugin.entries.size, observedStyles.size)
    }

    @Test fun otherPluginContributionsDoNotChangeWhenThePresetIsEnabled() {
        val source = JSONArray("""[{"role":"system","content":"Original"},
            {"role":"user","content":"Write a summary"}]""")
        val owner = PluginEntry("fixture", "1", "Fixture", enabled = true, generation = 1, registeredPrompts = 1)
        fun context(preset: ArmorPlugin?) = PluginRunContext("chat", { listOf(owner) }, { _, _, _ ->
            JSONObject().put("sections", JSONArray().put(JSONObject().put("name", "long-note")
                .put("order", 0).put("text", "A".repeat(12_000))))
                .put("user", JSONArray().put(JSONObject().put("name", "reference")
                    .put("order", 0).put("text", "START OF REFERENCE\n" + "B".repeat(12_000) + "\nEND OF REFERENCE")))
        }, replyPreset = preset)
        val without = context(null).project(source, 0, false)
        val with = context(ArmorPlugin.FUJIANG).project(source, 0, false)
        assertEquals(4, without.length())
        val reference = without.getJSONObject(2).getString("content")
        assertTrue(reference.contains("START OF REFERENCE"))
        assertFalse(reference.contains("END OF REFERENCE"))
        assertEquals(without.length() + 1, with.length())
        for (i in 0 until without.length()) {
            assertEquals(without.getJSONObject(i).toString(), with.getJSONObject(if (i < 2) i else i + 1).toString())
        }
    }

    @Test fun privateChatUsesTheLocalPresetWithoutLoadingOtherPlugins() {
        val context = requireNotNull(PluginRunContext.forChat("private", "run", true, ArmorPlugin.FUJIANG) {
            error("Private chat must not read the external plugin registry")
        })
        context.discover(emptyList())
        val request = context.project(JSONArray("""[{"role":"user","content":"hello"}]"""), 0, false)
        assertEquals(ArmorPlugin.FUJIANG.replyGuidance, request.getJSONObject(0).getString("content"))
        assertTrue(context.available().isEmpty())
    }

    @Test fun unknownAndMalformedSelectionsDoNotActivatePresets() {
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
