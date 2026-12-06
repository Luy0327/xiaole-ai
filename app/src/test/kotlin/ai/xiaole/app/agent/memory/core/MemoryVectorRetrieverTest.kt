/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryVectorRetrieverTest {
    @Test
    fun retrievesMostSimilarActiveAtomFirst() {
        val atoms = listOf(
            atom("a", "用户喜欢上海的生煎"),
            atom("b", "用户在上海工作"),
            atom("c", "用户养了一只猫"),
        )

        val results = MemoryVectorRetriever.search("上海生煎", atoms, limit = 3)

        assertTrue(results.isNotEmpty())
        assertEquals("a", results.first().first.atomId)
    }

    @Test
    fun blankQueryReturnsNothing() {
        assertTrue(MemoryVectorRetriever.search("", listOf(atom("a", "用户在上海工作")), 3).isEmpty())
        assertTrue(MemoryVectorRetriever.search("上海", emptyList(), 3).isEmpty())
    }

    private fun atom(id: String, text: String) = MemoryAtom(
        atomId = id,
        owner = MemoryOwnerKey.Assistant,
        subject = "user",
        predicate = "note",
        objectText = text,
        representation = text,
        confidence = 0.9,
        importance = 50,
        pinned = false,
        state = MemoryAtomState.ACTIVE,
        revision = 1,
        factKey = null,
        validFrom = null,
        validTo = null,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
