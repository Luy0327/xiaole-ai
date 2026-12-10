package ai.xiaole.app.ui.model

import ai.xiaole.app.agent.device.RootAccessStatus
import ai.xiaole.app.agent.rootworker.RootWorkerConnectionState
import ai.xiaole.app.agent.rootworker.RootWorkerStatus
import ai.xiaole.app.R
import ai.xiaole.app.ui.model.PermissionHealthItemUi
import ai.xiaole.app.ui.model.PermissionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemDiagnosticsProjectionTest {
    @Test
    fun diagnosticPermissionIdsResolveToExistingPermissionActionTargets() {
        val expectedTargets = mapOf(
            "local_network" to PermissionDiagnosticTarget.LocalNetwork,
            "calendar" to PermissionDiagnosticTarget.RequestCalendarPermission,
            "notification_policy" to PermissionDiagnosticTarget.NotificationPolicySettings,
            "accessibility" to PermissionDiagnosticTarget.AccessibilitySettings,
            "overlay" to PermissionDiagnosticTarget.OverlaySettings,
            "background" to PermissionDiagnosticTarget.BackgroundSettings,
            "app_list" to PermissionDiagnosticTarget.AppListSettings,
            "location" to PermissionDiagnosticTarget.LocationSettings,
            "notification_history" to PermissionDiagnosticTarget.NotificationHistorySettings,
            "usage_access" to PermissionDiagnosticTarget.UsageAccessSettings,
            "notifications" to PermissionDiagnosticTarget.NotificationSettings,
            "root" to PermissionDiagnosticTarget.RootSettings,
        )
        expectedTargets.forEach { (id, target) ->
            assertEquals("Unexpected target for $id", target, diagnosticPermissionTarget(id))
        }
        assertEquals(null, diagnosticPermissionTarget("not_a_permission"))
    }

    @Test
    fun projectsOnlyKnownPermissionAndRootWorkerFacts() {
        val result = buildSystemDiagnostics(
            permissions = listOf(
                PermissionHealthItemUi("overlay", "Overlay", "Used by the floating assistant", PermissionStatusUi.Missing, "Open settings"),
            ),
            rootStatus = RootAccessStatus.DENIED,
            rootReasonCode = "ROOT_DENIED",
            rootChecking = false,
            worker = RootWorkerStatus(
                state = RootWorkerConnectionState.INCOMPATIBLE,
                protocolVersion = 2,
                reasonCode = "WORKER_PROTOCOL_MISMATCH",
            ),
            expectedWorkerProtocol = 3,
        )

        assertEquals(DiagnosticStatus.MISSING, result.first { it.id == "permission:overlay" }.status)
        assertEquals(DiagnosticStatus.WARNING, result.first { it.id == "root" }.status)
        assertEquals(DiagnosticStatus.WARNING, result.first { it.id == "worker" }.status)
        assertEquals(R.string.ui2_diagnostics_root, result.first { it.id == "root" }.titleResource)
        assertEquals(R.string.ui2_diagnostics_worker_title, result.first { it.id == "worker" }.titleResource)
        assertEquals(R.string.ui2_diagnostics_protocol_versions, result.first { it.id == "worker" }.detailResource)
        assertEquals(listOf(2, 3), result.first { it.id == "worker" }.detailFormatArgs)
        assertEquals("WORKER_PROTOCOL_MISMATCH", result.first { it.id == "worker" }.reasonCode)
    }

    @Test
    fun unknownWorkerStateIsNotProjectedAsReady() {
        val result = buildSystemDiagnostics(
            permissions = emptyList(),
            rootStatus = RootAccessStatus.UNKNOWN,
            rootReasonCode = "ROOT_STATUS_UNKNOWN",
            rootChecking = true,
            worker = null,
            expectedWorkerProtocol = 3,
        )

        assertEquals(DiagnosticStatus.CHECKING, result.first { it.id == "root" }.status)
        assertEquals(DiagnosticStatus.UNKNOWN, result.first { it.id == "worker" }.status)
        assertEquals(null, result.first { it.id == "worker" }.reasonCode)
    }

    @Test
    fun rootStatusesPreserveCheckingAndUnknownStates() {
        assertEquals(DiagnosticStatus.CHECKING, rootDiagnosticStatus(RootAccessStatus.UNKNOWN, checking = true))
        assertEquals(DiagnosticStatus.MISSING, rootDiagnosticStatus(RootAccessStatus.UNAVAILABLE, checking = false))
        assertEquals(DiagnosticStatus.WARNING, rootDiagnosticStatus(RootAccessStatus.TIMED_OUT, checking = false))
    }

    @Test
    fun rootAndWorkerDiagnosticsUseLocalizedResourceDetailsInsteadOfEnumNames() {
        val checking = buildSystemDiagnostics(
            permissions = emptyList(),
            rootStatus = RootAccessStatus.UNKNOWN,
            rootReasonCode = "ROOT_STATUS_UNKNOWN",
            rootChecking = true,
            worker = RootWorkerStatus(state = RootWorkerConnectionState.STARTING),
        )
        val unknown = buildSystemDiagnostics(
            permissions = emptyList(),
            rootStatus = RootAccessStatus.UNAVAILABLE,
            rootReasonCode = "ROOT_UNAVAILABLE",
            rootChecking = false,
            worker = null,
        )

        assertEquals(R.string.ui2_diagnostics_checking, checking.first { it.id == "root" }.detailResource)
        assertEquals(R.string.ui2_diagnostics_worker_starting, checking.first { it.id == "worker" }.detailResource)
        assertEquals(R.string.ui2_diagnostics_root_unavailable, unknown.first { it.id == "root" }.detailResource)
        assertEquals(R.string.ui2_diagnostics_worker_unknown, unknown.first { it.id == "worker" }.detailResource)
    }

    @Test
    fun workerUnavailableNoteIsProjectedOnlyForUnknownOrUnavailableStates() {
        val expectedVisibility = mapOf(
            null to true,
            RootWorkerConnectionState.STOPPED to true,
            RootWorkerConnectionState.UNAVAILABLE to true,
            RootWorkerConnectionState.CRASHED to true,
            RootWorkerConnectionState.SELF_SUPERSEDED to true,
            RootWorkerConnectionState.STARTING to false,
            RootWorkerConnectionState.READY to false,
            RootWorkerConnectionState.INCOMPATIBLE to false,
        )

        expectedVisibility.forEach { (state, expected) ->
            val worker = state?.let { RootWorkerStatus(state = it) }
            val projectedWorker = buildSystemDiagnostics(
                permissions = emptyList(),
                rootStatus = RootAccessStatus.GRANTED,
                rootReasonCode = "",
                rootChecking = false,
                worker = worker,
            ).first { it.id == "worker" }

            assertEquals("Unexpected footer visibility for $state", expected, projectedWorker.showWorkerUnavailableNote)
        }
    }

    @Test
    fun protocolMismatchCarriesActualAndExpectedValuesForLocalizedFormatting() {
        val worker = buildSystemDiagnostics(
            permissions = emptyList(),
            rootStatus = RootAccessStatus.GRANTED,
            rootReasonCode = "",
            rootChecking = false,
            worker = RootWorkerStatus(
                state = RootWorkerConnectionState.INCOMPATIBLE,
                protocolVersion = 2,
                reasonCode = "WORKER_PROTOCOL_MISMATCH",
            ),
            expectedWorkerProtocol = 3,
        ).first { it.id == "worker" }

        assertEquals(R.string.ui2_diagnostics_protocol_versions, worker.detailResource)
        assertEquals(listOf(2, 3), worker.detailFormatArgs)
    }
}
