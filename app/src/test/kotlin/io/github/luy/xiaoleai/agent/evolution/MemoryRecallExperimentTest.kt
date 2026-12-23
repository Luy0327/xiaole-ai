package io.github.luy.xiaoleai.agent.evolution

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRecallExperimentTest {
    @Test
    fun candidatePassesEverySampleWhileBaselineFailsTheCounterexample() {
        val report = MemoryRecallExperiment.run(now = 0L)

        assertTrue(report.candidatePassed)
        assertFalse(report.baselinePassed)
        assertTrue(report.candidateBetter)
        val counterexample = report.outcomes.single { it.sampleId == "temporary_episode_counterexample" }
        assertEquals("episodic-today-light", counterexample.baselineFirstId)
        assertEquals("fact-taste-long-term", counterexample.candidateFirstId)
        assertFalse(counterexample.heldOut)
    }

    @Test
    fun heldOutSampleIsMarkedAndAlsoPassesForTheCandidate() {
        val heldOut = MemoryRecallExperiment.run(now = 0L).outcomes.single { it.sampleId == "heldout_procedure_among_noise" }

        assertTrue(heldOut.heldOut)
        assertEquals("procedure-export", heldOut.candidateFirstId)
        assertTrue(heldOut.candidatePassed)
    }
}
