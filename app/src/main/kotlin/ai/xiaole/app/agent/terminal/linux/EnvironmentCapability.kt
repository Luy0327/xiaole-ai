package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend

internal data class EnvironmentKey(
    val distribution: LinuxDistribution,
    val backend: LinuxExecutionBackend,
    val rootfsPath: String,
    val installationId: String,
)

internal enum class ComponentInstallState {
    ABSENT,
    INSTALLING,
    INSTALLED,
    INTERRUPTED,
}

internal enum class ComponentCheckState {
    NOT_CHECKED,
    PASSED,
    FAILED,
    STALE,
    UNSUPPORTED,
}

internal data class ComponentCapability(
    val componentId: String,
    val revision: Int,
    val version: String?,
    val installState: ComponentInstallState,
    val checkState: ComponentCheckState,
    val checkedAt: Long? = null,
    val reasonCode: String? = null,
    val checks: List<CapabilityCheck> = emptyList(),
)

internal data class CapabilityCheck(
    val id: String,
    val passed: Boolean,
    val code: String? = null,
    val summary: String,
)

internal data class EnvironmentSnapshot(
    val key: EnvironmentKey,
    val components: List<ComponentCapability>,
    val capturedAt: Long,
    val recordIssue: String? = null,
)

internal data class LegacyInstalledComponent(
    val componentId: String,
    val revision: Int,
    val version: String?,
)
