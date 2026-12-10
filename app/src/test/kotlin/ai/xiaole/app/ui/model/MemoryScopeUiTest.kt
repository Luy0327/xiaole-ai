package ai.xiaole.app.ui.model

import ai.xiaole.app.agent.roleplay.RoleplayBinding
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryScopeUiTest {
    @Test
    fun roleplayJsonMustDecodeAndValidateTheSerializedBinding() {
        val encoded = Json.encodeToString(RoleplayBinding("role_1", "{}", "Binding name"))
        val blankName = Json.encodeToString(RoleplayBinding("role_1", "{}", ""))

        assertEquals(
            MemoryScopeUi("role_1", "Binding name"),
            memoryScopeFromRoleplayJson(encoded, "Card name"),
        )
        assertEquals(
            MemoryScopeUi("role_1", "Card name"),
            memoryScopeFromRoleplayJson(blankName, "Card name"),
        )

        val invalidBindings = listOf(
            null,
            "",
            "  ",
            "{broken",
            "{}",
            Json.encodeToString(RoleplayBinding("", "{}", "No ID")),
            Json.encodeToString(RoleplayBinding("bad/id", "{}", "Invalid ID")),
            Json.encodeToString(RoleplayBinding("x".repeat(129), "{}", "Long ID")),
            "{\"characterId\":42,\"cardSnapshotJson\":\"{}\",\"characterName\":\"Wrong type\"}",
            "role_1",
        )
        invalidBindings.forEach { roleplayJson ->
            assertEquals(null, memoryScopeFromRoleplayJson(roleplayJson, "Card"))
        }
    }

    @Test
    fun managementScopeIsAvailableOnlyForValidCurrentRoleplay() {
        assertEquals(null, memoryScopeForCurrentRoleplay(null, null))
        assertEquals(null, memoryScopeForCurrentRoleplay("", "Character"))
        assertEquals(null, memoryScopeForCurrentRoleplay("bad/id", "Character"))

        assertEquals(
            MemoryScopeUi(characterId = "role_1", characterName = "Mira"),
            memoryScopeForCurrentRoleplay("role_1", "Mira"),
        )
    }

    @Test
    fun characterManagementScopeIsReadOnlyAndAssistantScopeIsEditable() {
        assertFalse(MemoryScopeUi.Assistant.isReadOnly)
        assertTrue(MemoryScopeUi(characterId = "role_1", characterName = "Mira").isReadOnly)
    }
}
