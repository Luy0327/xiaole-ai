package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import java.util.UUID

internal fun managedVersionDirectory(componentId: String, version: String, operation: EnvironmentInstallOperation): String {
    require(componentId.matches(Regex("[a-z][a-z0-9_-]{0,63}")))
    require(version.matches(Regex("[A-Za-z0-9][A-Za-z0-9.+_-]{0,127}")))
    val suffix = if (operation == EnvironmentInstallOperation.INSTALL) "" else "-${UUID.randomUUID()}"
    return "/opt/xiaole/$componentId/$version$suffix"
}

internal enum class EnvironmentComponentAction { INSTALL, CHECK, REPAIR, UPDATE, CANCEL }

internal data class StorageEstimate(
    val downloadBytes: Long,
    val additionalBytes: Long?,
    val measuredAt: Long,
)

internal class EnvironmentComponentActions {
    fun availableActions(
        snapshot: EnvironmentSnapshot,
        componentId: String,
        activeTask: EnvironmentInstallTask? = null,
    ): Set<EnvironmentComponentAction> {
        if (componentId !in EnvironmentDoctor.COMPONENT_IDS) return emptySet()
        if (activeTask?.state in EnvironmentInstallState.activeStates) {
            return if (activeTask?.request?.key == snapshot.key && activeTask.request.componentId == componentId) {
                setOf(EnvironmentComponentAction.CANCEL)
            } else emptySet()
        }
        val components = snapshot.components.associateBy { it.componentId }
        val component = components[componentId]
        val installed = component?.installState != null && component.installState != ComponentInstallState.ABSENT
        fun installed(id: String) = components[id]?.installState == ComponentInstallState.INSTALLED
        val dependenciesReady = when (componentId) {
            EnvironmentDoctor.BASE -> true
            EnvironmentDoctor.COMMON_TOOLS -> installed(EnvironmentDoctor.BASE)
            else -> installed(EnvironmentDoctor.BASE) && installed(EnvironmentDoctor.COMMON_TOOLS)
        }
        return buildSet {
            if (installed) add(EnvironmentComponentAction.CHECK)
            if (!dependenciesReady || component?.checkState == ComponentCheckState.UNSUPPORTED) return@buildSet
            if (!installed) add(EnvironmentComponentAction.INSTALL)
            else if (componentId != EnvironmentDoctor.BASE) {
                add(EnvironmentComponentAction.REPAIR)
                val pinned = pinnedVersion(snapshot.key.distribution, componentId)
                if (component?.version != null && pinned != null && isNewer(pinned, component.version)) {
                    add(EnvironmentComponentAction.UPDATE)
                }
            }
        }
    }

    fun storageEstimate(distribution: LinuxDistribution, componentId: String, abis: List<String>): StorageEstimate {
        val tool = when (componentId) {
            EnvironmentDoctor.PYTHON -> ManagedLinuxTool.UV
            EnvironmentDoctor.NODE -> ManagedLinuxTool.NODE
            else -> null
        }
        val bytes = when {
            componentId == EnvironmentDoctor.APK_ANALYSIS -> LinuxApkAnalysisInstaller.ARTIFACTS.sumOf { it.sizeBytes }
            tool != null -> PinnedLinuxToolArtifacts.artifactFor(tool, distribution, abis)?.sizeBytes ?: 0L
            else -> 0L
        }
        return StorageEstimate(bytes, null, System.currentTimeMillis())
    }

    private fun pinnedVersion(distribution: LinuxDistribution, componentId: String): String? = when (componentId) {
        EnvironmentDoctor.NODE -> PinnedLinuxToolArtifacts.artifactFor(ManagedLinuxTool.NODE, distribution, listOf("arm64-v8a"))?.version
        EnvironmentDoctor.PYTHON -> PinnedLinuxToolArtifacts.artifactFor(ManagedLinuxTool.UV, distribution, listOf("arm64-v8a"))?.version
        else -> null
    }

    private fun isNewer(candidate: String, installed: String): Boolean {
        fun parts(value: String): List<Int> {
            val pieces = value.trimStart('v').split('.').take(3)
            val numbers = pieces.mapNotNull(String::toIntOrNull)
            return if (numbers.size == pieces.size) numbers else emptyList()
        }
        val next = parts(candidate)
        val previous = parts(installed)
        if (next.isEmpty() || previous.isEmpty()) return false
        for (index in 0 until maxOf(next.size, previous.size)) {
            val comparison = (next.getOrElse(index) { 0 }).compareTo(previous.getOrElse(index) { 0 })
            if (comparison != 0) return comparison > 0
        }
        return false
    }
}
