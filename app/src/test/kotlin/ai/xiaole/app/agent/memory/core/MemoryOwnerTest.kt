package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryOwnerTest {
    @Test
    fun nullRoleplayFallsBackToAssistant() {
        assertEquals(MemoryOwnerKey.Assistant, MemoryOwners.forRoleplayJson(null))
        assertEquals(MemoryOwnerKey.Assistant, MemoryOwners.forRoleplayJson(""))
    }

    @Test
    fun characterRoleplayUsesCharacterOwner() {
        assertEquals(
            MemoryOwnerKey.character("c1"),
            MemoryOwners.forRoleplayJson("""{"characterId":"c1"}"""),
        )
    }

    @Test
    fun malformedRoleplayFallsBackToAssistant() {
        assertEquals(MemoryOwnerKey.Assistant, MemoryOwners.forRoleplayJson("not-json"))
        assertEquals(MemoryOwnerKey.Assistant, MemoryOwners.forRoleplayJson("""{"characterId":""}"""))
    }

    @Test
    fun storageKeyIsStable() {
        assertEquals("assistant", MemoryOwners.storageKey(MemoryOwnerKey.Assistant))
        assertEquals("character:c1", MemoryOwners.storageKey(MemoryOwnerKey.character("c1")))
    }
}
