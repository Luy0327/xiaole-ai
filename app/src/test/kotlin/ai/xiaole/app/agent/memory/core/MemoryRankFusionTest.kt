package ai.xiaole.app.agent.memory.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRankFusionTest {
    @Test
    fun multiChannelConsensusOutranksSingleChannelTopHit() {
        val shared = atom("shared")
        val results = MemoryRankFusion.fuse(
            listOf(
                listOf(shared, atom("keyword-only")),
                listOf(atom("vector-only"), atom("vector-second"), atom("vector-third"), atom("vector-fourth"), shared),
            ),
        )

        assertEquals("shared", results.first().atom.atomId)
        assertEquals(1.0 / 61 + 1.0 / 65, results.first().score, 1e-12)
        assertEquals(1.0, results.first().normalizedScore, 0.0)
    }

    @Test
    fun repeatedAtomWithinOneChannelContributesOnlyItsFirstRank() {
        val repeated = atom("repeated")
        val results = MemoryRankFusion.fuse(
            listOf(listOf(repeated, repeated, atom("next")), listOf(repeated)),
        )

        assertEquals(listOf("repeated", "next"), results.map { it.atom.atomId })
        assertEquals(1.0 / 61 + 1.0 / 61, results.first().score, 1e-12)
        assertEquals(1.0 / 62, results.last().score, 1e-12)
    }

    @Test
    fun fusionNormalizesScoresAndUsesStableIdTieBreaks() {
        val results = MemoryRankFusion.fuse(
            listOf(
                listOf(atom("b"), atom("a")),
                listOf(atom("a"), atom("b")),
                listOf(atom("c")),
            ),
        )

        assertEquals(listOf("a", "b", "c"), results.map { it.atom.atomId })
        assertTrue(results.all { it.normalizedScore in 0.0..1.0 })
        assertEquals(1.0, results.first().normalizedScore, 0.0)
        assertEquals((1.0 / 61) / (1.0 / 61 + 1.0 / 62), results.last().normalizedScore, 1e-12)
    }

    @Test
    fun rrfImprovesSyntheticMrrWithoutLosingRecallAtFive() {
        val cases = listOf(
            RecallCase(
                keyword = listOf("a" to 1.0, "b" to 0.5),
                vector = listOf("b" to 1.0, "x" to 0.2, "a" to 0.15),
                expected = "b",
            ),
            RecallCase(
                keyword = listOf("p" to 2.0, "a" to 1.5, "q" to 0.3),
                vector = listOf("a" to 0.95, "r" to 0.9),
                expected = "a",
            ),
        )
        val legacyRankings = cases.map { testCase ->
            val keywordIds = testCase.keyword.mapTo(mutableSetOf()) { it.first }
            val candidates = testCase.keyword.map { (atomId, score) ->
                atomId to MemoryScorer.score(score, ageDays = 0, importance = 50, confidence = 1.0)
            } + testCase.vector.filterNot { it.first in keywordIds }.map { (atomId, cosine) ->
                atomId to MemoryScorer.score(cosine * 4.0, ageDays = 0, importance = 50, confidence = 1.0)
            }
            candidates.sortedByDescending { it.second }.map { it.first }
        }
        val fusedRankings = cases.map { testCase ->
            val keyword = testCase.keyword.map { atom(it.first) }
            val vector = testCase.vector.map { atom(it.first) }
            MemoryRankFusion.fuse(listOf(keyword, vector)).map { it.atom.atomId }
        }
        val legacyRecallAtFive = cases.zip(legacyRankings).count { (testCase, ranking) ->
            testCase.expected in ranking.take(5)
        }.toDouble() / cases.size
        val fusedRecallAtFive = cases.zip(fusedRankings).count { (testCase, ranking) ->
            testCase.expected in ranking.take(5)
        }.toDouble() / cases.size
        val legacyMrrAtFive = cases.zip(legacyRankings).map { (testCase, ranking) ->
            reciprocalRank(testCase.expected, ranking, 5)
        }.average()
        val fusedMrrAtFive = cases.zip(fusedRankings).map { (testCase, ranking) ->
            reciprocalRank(testCase.expected, ranking, 5)
        }.average()

        assertEquals(1.0, legacyRecallAtFive, 0.0)
        assertEquals(legacyRecallAtFive, fusedRecallAtFive, 0.0)
        assertEquals(1.0 / 3, legacyMrrAtFive, 1e-12)
        assertEquals(1.0, fusedMrrAtFive, 0.0)
    }

    @Test
    fun emptyChannelsProduceNoCandidates() {
        assertTrue(MemoryRankFusion.fuse(emptyList()).isEmpty())
        assertTrue(MemoryRankFusion.fuse(listOf(emptyList())).isEmpty())
    }

    private fun reciprocalRank(expected: String, ranking: List<String>, limit: Int): Double {
        val index = ranking.take(limit).indexOf(expected)
        return if (index < 0) 0.0 else 1.0 / (index + 1)
    }

    private data class RecallCase(
        val keyword: List<Pair<String, Double>>,
        val vector: List<Pair<String, Double>>,
        val expected: String,
    )

    private fun atom(atomId: String) = MemoryAtom(
        atomId = atomId,
        owner = MemoryOwnerKey.Assistant,
        subject = "user",
        predicate = "fact",
        objectText = atomId,
        representation = atomId,
        confidence = 1.0,
        importance = 50,
        pinned = false,
        state = MemoryAtomState.ACTIVE,
        revision = 1,
        factKey = null,
        validFrom = null,
        validTo = null,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
