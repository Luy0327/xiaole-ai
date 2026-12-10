package ai.xiaole.app.ui.screens.dashboard

import ai.xiaole.app.agent.tool.AgentToolCapabilities
import ai.xiaole.app.agent.tool.AgentToolRequirements
import ai.xiaole.app.agent.tool.RootRequirement

internal enum class CapabilityAvailability {
    AVAILABLE,
    ROOT_REQUIRED,
    ROOT_OPTIONAL,
    ACCESSIBILITY_REQUIRED,
    NOTIFICATION_ACCESS_REQUIRED,
    USAGE_ACCESS_REQUIRED,
    LOCATION_PERMISSION_REQUIRED,
    CALENDAR_PERMISSION_REQUIRED,
    DEVICE_UNSUPPORTED,
    LSPOSED_REQUIRED,
    NEEDS_CHECK,
}

internal fun toolAvailability(
    toolId: String,
    capabilities: AgentToolCapabilities,
): CapabilityAvailability {
    val requirement = AgentToolRequirements.find(toolId) ?: return CapabilityAvailability.NEEDS_CHECK
    val unavailable = capabilities.unavailableCode(toolId)
    return when (unavailable) {
        "ROOT_REQUIRED" -> CapabilityAvailability.ROOT_REQUIRED
        "ACCESSIBILITY_UNAVAILABLE" -> CapabilityAvailability.ACCESSIBILITY_REQUIRED
        "NOTIFICATION_ACCESS_REQUIRED" -> CapabilityAvailability.NOTIFICATION_ACCESS_REQUIRED
        "APP_USAGE_ACCESS_REQUIRED" -> CapabilityAvailability.USAGE_ACCESS_REQUIRED
        "LOCATION_PERMISSION_REQUIRED" -> CapabilityAvailability.LOCATION_PERMISSION_REQUIRED
        "CALENDAR_PERMISSION_REQUIRED" -> CapabilityAvailability.CALENDAR_PERMISSION_REQUIRED
        "DEVICE_UNSUPPORTED" -> CapabilityAvailability.DEVICE_UNSUPPORTED
        "LSPOSED_REQUIRED" -> CapabilityAvailability.LSPOSED_REQUIRED
        "UNKNOWN_TOOL" -> CapabilityAvailability.NEEDS_CHECK
        null -> if (requirement.rootRequirement == RootRequirement.PARTIAL && !capabilities.rootAvailable) {
            CapabilityAvailability.ROOT_OPTIONAL
        } else {
            CapabilityAvailability.AVAILABLE
        }
        else -> CapabilityAvailability.NEEDS_CHECK
    }
}
