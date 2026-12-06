package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Test

class StructuredMemoryPinsTest {
    @Test
    fun sameOwnerAndRevisionKeepsFirstStableContext() {
        val first = StructuredMemoryContext("stable-a", "")
        val changed = StructuredMemoryContext("stable-b", "")

        assertEquals(first, StructuredMemoryPins.contextFor("c1", MemoryOwnerKey.Assistant, "1", first))
        assertEquals(first, StructuredMemoryPins.contextFor("c1", MemoryOwnerKey.Assistant, "1", changed))
    }

    @Test
    fun revisionChangeRefreshesPinAndOwnersRemainSeparate() {
        val assistant = StructuredMemoryContext("assistant", "")
        val updated = StructuredMemoryContext("updated", "")
        val character = StructuredMemoryContext("character", "")

        StructuredMemoryPins.contextFor("c2", MemoryOwnerKey.Assistant, "1", assistant)
        assertEquals(updated, StructuredMemoryPins.contextFor("c2", MemoryOwnerKey.Assistant, "2", updated))
        assertEquals(character, StructuredMemoryPins.contextFor("c2", MemoryOwnerKey.character("x"), "2", character))
    }

    @Test
    fun forgetAllowsFreshPin() {
        StructuredMemoryPins.contextFor(
            "c3",
            MemoryOwnerKey.Assistant,
            "1",
            StructuredMemoryContext("old", ""),
        )
        StructuredMemoryPins.forget("c3")

        val fresh = StructuredMemoryContext("fresh", "")
        assertEquals(fresh, StructuredMemoryPins.contextFor("c3", MemoryOwnerKey.Assistant, "1", fresh))
    }
}
