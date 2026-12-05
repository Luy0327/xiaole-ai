package ai.xiaole.app.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootAccessStatusModelTest {
    @Test
    fun installedManagerAndSuPresenceNeverSubstituteForConfirmedAuthorization() {
        val managerDetected = RootAccessState(
            status = RootAccessStatus.NOT_GRANTED,
            suPresent = true,
            backend = RootBackend.BAKASU,
        )

        assertFalse(managerDetected.isGranted)
        assertEquals("ROOT_NOT_GRANTED", managerDetected.reasonCode)
        assertEquals(RootBackend.BAKASU, managerDetected.backend)
    }

    @Test
    fun rootStatusMapsToStableNonSensitiveReasonCodes() {
        assertEquals("ROOT_STATUS_UNKNOWN", RootAccessState().reasonCode)
        assertEquals("ROOT_UNAVAILABLE", RootAccessState(RootAccessStatus.UNAVAILABLE).reasonCode)
        assertEquals("ROOT_GRANTED", RootAccessState(RootAccessStatus.GRANTED).reasonCode)
        assertEquals("ROOT_DENIED", RootAccessState(RootAccessStatus.DENIED).reasonCode)
        assertEquals("ROOT_PROBE_TIMED_OUT", RootAccessState(RootAccessStatus.TIMED_OUT).reasonCode)
    }
}
