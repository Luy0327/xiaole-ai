package ai.xiaole.app.ui.screens.dashboard

import ai.xiaole.app.agent.device.RootAccessStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardSnapshotTest {
    @Test
    fun rootCapabilityFailsClosedUntilAGrantIsConfirmed() {
        assertEquals(DashboardCapability.READY, dashboardRootCapability(RootAccessStatus.GRANTED))
        assertEquals(DashboardCapability.CHECKING, dashboardRootCapability(RootAccessStatus.UNKNOWN))
        assertEquals(DashboardCapability.ACTION_REQUIRED, dashboardRootCapability(RootAccessStatus.NOT_GRANTED))
        assertEquals(DashboardCapability.ACTION_REQUIRED, dashboardRootCapability(RootAccessStatus.DENIED))
        assertEquals(DashboardCapability.UNAVAILABLE, dashboardRootCapability(RootAccessStatus.UNAVAILABLE))
        assertEquals(DashboardCapability.ACTION_REQUIRED, dashboardRootCapability(RootAccessStatus.TIMED_OUT))
    }

    @Test
    fun activeTaskCountIncludesChatTerminalAndDetachedTasks() {
        assertEquals(0, dashboardActiveTaskCount(false, terminalSessionsRunning = 0, detachedTasksRunning = 0))
        assertEquals(1, dashboardActiveTaskCount(true, terminalSessionsRunning = 0, detachedTasksRunning = 0))
        assertEquals(4, dashboardActiveTaskCount(true, terminalSessionsRunning = 2, detachedTasksRunning = 1))
    }
}
