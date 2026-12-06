package ai.xiaole.app.agent.memory.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFtsScoreTest {
    @Test
    fun emptyMatchInfoScoresZero() {
        assertEquals(0.0, MemoryFtsScore.score(ByteArray(0)), 0.0)
    }

    @Test
    fun currentHitsAndDocumentFrequencyRaiseTheScore() {
        val rare = matchInfo(currentHits = 2, allHits = 2, documentCount = 1)
        val common = matchInfo(currentHits = 2, allHits = 200, documentCount = 100)

        assertTrue(MemoryFtsScore.score(rare) > MemoryFtsScore.score(common))
    }

    private fun matchInfo(currentHits: Int, allHits: Int, documentCount: Int): ByteArray =
        ByteBuffer.allocate(32)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putInt(2)
            .putInt(0)
            .putInt(0)
            .putInt(0)
            .putInt(currentHits)
            .putInt(allHits)
            .putInt(documentCount)
            .array()
}
