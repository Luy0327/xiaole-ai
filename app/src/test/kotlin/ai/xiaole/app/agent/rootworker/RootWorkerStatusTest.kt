package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Test

class RootWorkerStatusTest {
    @Test
    fun protocolMismatchNeverReportsWorkerReady() {
        assertEquals(RootWorkerConnectionState.READY, workerStatusAfterHandshake(3, 3).state)
        assertEquals(RootWorkerConnectionState.INCOMPATIBLE, workerStatusAfterHandshake(3, 2).state)
        assertEquals(RootWorkerConnectionState.UNAVAILABLE, workerStatusAfterHandshake(3, null).state)
    }
}
