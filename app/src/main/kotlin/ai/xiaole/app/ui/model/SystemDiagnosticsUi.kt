package ai.xiaole.app.ui.model

import ai.xiaole.app.agent.device.RootAccessStatus
import ai.xiaole.app.agent.rootworker.RootWorkerConnectionState
import ai.xiaole.app.agent.rootworker.RootWorkerStatus
import ai.xiaole.app.agent.rootworker.expectedRootWorkerProtocolVersion
import ai.xiaole.app.R

internal enum class DiagnosticStatus { READY, MISSING, WARNING, DISABLED, CHECKING, UNKNOWN }

internal fun rootDiagnosticStatus(status: RootAccessStatus, checking: Boolean): DiagnosticStatus = when {
    checking || status == RootAccessStatus.UNKNOWN -> DiagnosticStatus.CHECKING
    status == RootAccessStatus.GRANTED -> DiagnosticStatus.READY
    status == RootAccessStatus.DENIED || status == RootAccessStatus.TIMED_OUT -> DiagnosticStatus.WARNING
    else -> DiagnosticStatus.MISSING
}

internal fun workerDiagnosticStatus(status: RootWorkerStatus?): DiagnosticStatus = when {
    status == null -> DiagnosticStatus.UNKNOWN
    status.state == RootWorkerConnectionState.INCOMPATIBLE -> DiagnosticStatus.WARNING
    status.state == RootWorkerConnectionState.READY -> DiagnosticStatus.READY
    status.state == RootWorkerConnectionState.STARTING -> DiagnosticStatus.CHECKING
    else -> DiagnosticStatus.UNKNOWN
}

internal data class DiagnosticItemUi(
    val id: String,
    val title: String,
    val detail: String,
    val status: DiagnosticStatus,
    val reasonCode: String? = null,
    val detailResource: Int = 0,
    val detailFormatArgs: List<Any> = emptyList(),
    val titleResource: Int = 0,
    val showWorkerUnavailableNote: Boolean = false,
)

internal enum class PermissionDiagnosticTarget {
    LocalNetwork, RequestCalendarPermission, NotificationPolicySettings, AccessibilitySettings,
    OverlaySettings, BackgroundSettings, AppListSettings, LocationSettings,
    NotificationHistorySettings, UsageAccessSettings, NotificationSettings, RootSettings,
}

internal fun diagnosticPermissionTarget(id: String): PermissionDiagnosticTarget? = when (id) {
    "local_network" -> PermissionDiagnosticTarget.LocalNetwork
    "calendar" -> PermissionDiagnosticTarget.RequestCalendarPermission
    "notification_policy" -> PermissionDiagnosticTarget.NotificationPolicySettings
    "accessibility" -> PermissionDiagnosticTarget.AccessibilitySettings
    "overlay" -> PermissionDiagnosticTarget.OverlaySettings
    "background" -> PermissionDiagnosticTarget.BackgroundSettings
    "app_list" -> PermissionDiagnosticTarget.AppListSettings
    "location" -> PermissionDiagnosticTarget.LocationSettings
    "notification_history" -> PermissionDiagnosticTarget.NotificationHistorySettings
    "usage_access" -> PermissionDiagnosticTarget.UsageAccessSettings
    "notifications" -> PermissionDiagnosticTarget.NotificationSettings
    "root" -> PermissionDiagnosticTarget.RootSettings
    else -> null
}

internal fun shouldShowWorkerUnavailableNote(status: RootWorkerStatus?): Boolean =
    status == null || status.state in setOf(
        RootWorkerConnectionState.STOPPED,
        RootWorkerConnectionState.UNAVAILABLE,
        RootWorkerConnectionState.CRASHED,
        RootWorkerConnectionState.SELF_SUPERSEDED,
    )

internal fun buildSystemDiagnostics(
    permissions: List<PermissionHealthItemUi>,
    rootStatus: RootAccessStatus,
    rootReasonCode: String,
    rootChecking: Boolean,
    worker: RootWorkerStatus?,
    expectedWorkerProtocol: Int = expectedRootWorkerProtocolVersion(),
): List<DiagnosticItemUi> = buildList {
    permissions.forEach { permission ->
        add(
            DiagnosticItemUi(
                id = "permission:${permission.id}",
                title = permission.title,
                detail = permission.summary,
                status = when (permission.status) {
                    PermissionStatusUi.Available -> DiagnosticStatus.READY
                    PermissionStatusUi.Missing -> DiagnosticStatus.MISSING
                    PermissionStatusUi.Warning -> DiagnosticStatus.WARNING
                    PermissionStatusUi.Disabled -> DiagnosticStatus.DISABLED
                },
            ),
        )
    }
    add(
        DiagnosticItemUi(
            id = "root",
            title = "",
            titleResource = R.string.ui2_diagnostics_root,
            detail = "",
            detailResource = when {
                rootChecking || rootStatus == RootAccessStatus.UNKNOWN -> R.string.ui2_diagnostics_checking
                rootStatus == RootAccessStatus.GRANTED -> R.string.ui2_diagnostics_root_granted
                rootStatus == RootAccessStatus.UNAVAILABLE -> R.string.ui2_diagnostics_root_unavailable
                rootStatus == RootAccessStatus.TIMED_OUT -> R.string.ui2_diagnostics_root_timed_out
                else -> R.string.ui2_diagnostics_root_denied
            },
            status = rootDiagnosticStatus(rootStatus, rootChecking),
            reasonCode = rootReasonCode.takeUnless { rootStatus == RootAccessStatus.GRANTED },
        ),
    )
    add(
        worker?.let { status ->
            val mismatch = status.state == RootWorkerConnectionState.INCOMPATIBLE
            DiagnosticItemUi(
                id = "worker",
                title = "",
                titleResource = R.string.ui2_diagnostics_worker_title,
                detail = "",
                detailResource = when {
                    mismatch && status.protocolVersion != null -> R.string.ui2_diagnostics_protocol_versions
                    status.state == RootWorkerConnectionState.STARTING -> R.string.ui2_diagnostics_worker_starting
                    status.state == RootWorkerConnectionState.READY -> R.string.ui2_diagnostics_worker_ready
                    mismatch -> R.string.ui2_diagnostics_worker_incompatible
                    else -> R.string.ui2_diagnostics_worker_unknown
                },
                detailFormatArgs = if (mismatch && status.protocolVersion != null) listOf(status.protocolVersion, expectedWorkerProtocol) else emptyList(),
                status = workerDiagnosticStatus(status),
                reasonCode = status.reasonCode,
                showWorkerUnavailableNote = shouldShowWorkerUnavailableNote(status),
            )
        } ?: DiagnosticItemUi(
            id = "worker",
            title = "",
            titleResource = R.string.ui2_diagnostics_worker_title,
            detail = "",
            detailResource = R.string.ui2_diagnostics_worker_unknown,
            status = workerDiagnosticStatus(null),
            showWorkerUnavailableNote = shouldShowWorkerUnavailableNote(null),
        ),
    )
}
