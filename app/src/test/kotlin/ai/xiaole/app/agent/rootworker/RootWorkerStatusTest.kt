package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RootWorkerStatusTest {
    @Test
    fun snapshotDistinguishesUnavailableAndReadyWorkerHealth() {
        assertEquals(null, rootWorkerStatusSnapshot(false, null))
        assertEquals(
            RootWorkerConnectionState.UNAVAILABLE,
            rootWorkerStatusSnapshot(true, null, nowElapsedRealtimeMs = 5L)?.state,
        )
        val ready = rootWorkerStatusSnapshot(
            rootGranted = true,
            protocolVersion = RootWorkerContract.CURRENT_PROTOCOL_VERSION,
            nowElapsedRealtimeMs = 100L,
        )
        assertEquals(RootWorkerConnectionState.READY, ready?.state)
        assertEquals(RootWorkerContract.CURRENT_PROTOCOL_VERSION, ready?.protocolVersion)
        assertEquals(100L, ready?.lastTransitionAt)
    }


    @Test fun handshakeOutcomesMapToDistinctStatesAndCodes() {
        val unavailable = workerStatusAfterHandshake(1, null, nowElapsedRealtimeMs = 7L)
        assertEquals(RootWorkerConnectionState.UNAVAILABLE, unavailable.state)
        assertEquals(RootWorkerReasonCodes.WORKER_UNAVAILABLE, unavailable.reasonCode)
        assertEquals(7L, unavailable.lastTransitionAt)

        val incompatible = workerStatusAfterHandshake(1, 2, nowElapsedRealtimeMs = 8L)
        assertEquals(RootWorkerConnectionState.INCOMPATIBLE, incompatible.state)
        assertEquals(RootWorkerReasonCodes.WORKER_PROTOCOL_MISMATCH, incompatible.reasonCode)
        assertEquals(2, incompatible.protocolVersion)

        val ready = workerStatusAfterHandshake(1, 1, nowElapsedRealtimeMs = 9L)
        assertEquals(RootWorkerConnectionState.READY, ready.state)
        assertEquals(1, ready.protocolVersion)
    }

    @Test fun crashedStateIsDistinctFromTaskInterruptedVocabulary() {
        // worker 词表用 CRASHED；任务词表的 INTERRUPTED 属 App 对账派生，两者禁止混用
        val crashed = workerStatusCrashed(protocolVersion = 1, nowElapsedRealtimeMs = 5L)
        assertEquals(RootWorkerConnectionState.CRASHED, crashed.state)
        assertEquals(5L, crashed.lastTransitionAt)
        assertEquals(null, RootWorkerConnectionState.entries.find { it.name == "INTERRUPTED" })
    }

    @Test fun selfSupersededIsStateWithDedicatedReasonCode() {
        val superseded = workerStatusSuperseded(protocolVersion = 1, nowElapsedRealtimeMs = 6L)
        assertEquals(RootWorkerConnectionState.SELF_SUPERSEDED, superseded.state)
        assertEquals(RootWorkerReasonCodes.WORKER_SELF_SUPERSEDED, superseded.reasonCode)
    }

    @Test fun statusDefaultsAreStopped() {
        val status = RootWorkerStatus()
        assertEquals(RootWorkerConnectionState.STOPPED, status.state)
        assertNull(status.protocolVersion)
        assertEquals(0L, status.lastTransitionAt)
    }
}
