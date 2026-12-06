/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryVectorEncoderTest {
    @Test
    fun similarTextHasHigherCosineThanUnrelatedText() {
        val query = MemoryHashingVectorEncoder.encode("上海生煎")!!
        val similar = MemoryHashingVectorEncoder.encode("用户喜欢上海的生煎")!!
        val unrelated = MemoryHashingVectorEncoder.encode("明天可能会下雨")!!

        val similarScore = MemoryVectorMath.cosine(query, similar)
        val unrelatedScore = MemoryVectorMath.cosine(query, unrelated)

        assertTrue(similarScore > unrelatedScore)
        assertTrue(similarScore > 0.0)
    }

    @Test
    fun vectorsAreNormalizedAndBlankIsNull() {
        val vector = MemoryHashingVectorEncoder.encode("用户在上海工作")!!
        val norm = vector.sumOf { it.toDouble() * it }
        assertTrue(kotlin.math.abs(norm - 1.0) < 0.0001)
        assertNull(MemoryHashingVectorEncoder.encode("   "))
        assertNotNull(MemoryHashingVectorEncoder.encode("上海"))
    }
}
