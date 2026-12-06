/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRerankerTest {
    @Test
    fun nearDuplicateFactsAreNotChosenBackToBack(): Unit {
        val items = listOf(
            item("a", "用户喜欢上海的生煎", 1.0),
            item("b", "用户喜欢上海的生煎和锅贴", 0.98),
            item("c", "用户在上海工作", 0.85),
        )

        val reranked = MemoryReranker.rerank("用户喜欢什么", items, limit = 2)

        assertEquals("a", reranked[0].atomId)
        assertEquals("c", reranked[1].atomId)
    }

    @Test
    fun queryOverlapBreaksTies(): Unit {
        val items = listOf(
            item("a", "用户养了一只猫", 0.8),
            item("b", "用户在上海工作", 0.8),
        )

        val reranked = MemoryReranker.rerank("上海工作", items, limit = 1)

        assertEquals("b", reranked.single().atomId)
    }

    @Test
    fun respectsLimitAndEmptyQuery(): Unit {
        val items = listOf(
            item("a", "第一件事", 1.0),
            item("b", "第二件事", 0.5),
        )
        assertEquals(1, MemoryReranker.rerank("", items, 1).size)
        assertTrue(MemoryReranker.rerank("", items, 0).isEmpty())
    }

    private fun item(id: String, text: String, score: Double) = RecalledMemory(
        atomId = id,
        revision = 1,
        text = text,
        occurredAt = 0L,
        score = score,
    )
}
