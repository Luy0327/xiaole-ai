package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryScorerTest {
    @Test
    fun newerFactScoresHigherWhenOtherInputsMatch() {
        val recent = MemoryScorer.score(keywordScore = 1.0, ageDays = 0, importance = 50, confidence = 0.8)
        val old = MemoryScorer.score(keywordScore = 1.0, ageDays = 180, importance = 50, confidence = 0.8)

        assertTrue(recent > old)
    }

    @Test
    fun importanceAndConfidenceRaiseScore() {
        val ordinary = MemoryScorer.score(keywordScore = 1.0, ageDays = 30, importance = 20, confidence = 0.5)
        val important = MemoryScorer.score(keywordScore = 1.0, ageDays = 30, importance = 90, confidence = 0.95)

        assertTrue(important > ordinary)
    }

    @Test
    fun scoreStaysWithinZeroAndOne() {
        val low = MemoryScorer.score(keywordScore = -1.0, ageDays = Long.MAX_VALUE, importance = -5, confidence = -1.0)
        val high = MemoryScorer.score(keywordScore = Double.MAX_VALUE, ageDays = 0, importance = 200, confidence = 2.0)

        assertTrue(low in 0.0..1.0)
        assertTrue(high in 0.0..1.0)
    }
}
