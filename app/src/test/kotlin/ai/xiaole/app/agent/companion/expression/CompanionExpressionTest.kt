/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.expression

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionExpressionTest {
    @Test
    fun segmentsSplitOnSentenceBoundariesAndRespectLimit() {
        val segments = CompanionExpression.segments("你好。今天过得怎么样？我这边还好。", maxChars = 10)

        assertTrue(segments.size >= 2)
        assertTrue(segments.all { it.length <= 10 })
        assertEquals("你好。", segments.first())
    }

    @Test
    fun longSentenceIsChunked() {
        val segments = CompanionExpression.segments("啊".repeat(50), maxChars = 20)

        assertTrue(segments.size >= 2)
        assertTrue(segments.all { it.length <= 20 })
    }

    @Test
    fun ttsIntentSkipsEmptyAndCodeBlocks() {
        assertFalse(CompanionExpression.ttsIntent("").speak)
        assertFalse(CompanionExpression.ttsIntent("```kotlin\nval a = 1\n```").speak)
        val ok = CompanionExpression.ttsIntent("我在。今天聊了很多。")
        assertTrue(ok.speak)
        assertEquals(1, ok.segments.size)
    }
}
