package ai.xiaole.app.agent.plugin.dsh

import android.content.Context
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.TerminalExecutionContext
import ai.xiaole.app.agent.terminal.TerminalRuntime
import ai.xiaole.app.agent.terminal.terminalEnvironment
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.loadEnvironmentCapabilitySnapshot
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfileInstaller
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfiles
import ai.xiaole.app.agent.terminal.linux.PackageProfileInstallResult
import ai.xiaole.app.data.repository.LinuxEnvironmentSettingsRepository
import java.io.File

internal sealed interface DshHostInstallResult {
    data object AlreadyReady : DshHostInstallResult
    data object Installed : DshHostInstallResult
    data class EnvironmentNotReady(val profileId: String) : DshHostInstallResult
    data class DependencyMissing(val profileId: String, val dependencyId: String) : DshHostInstallResult
    data class Failed(val profileId: String, val stage: String) : DshHostInstallResult
}

internal object DshPluginRuntimePaths {
    const val GUEST_HOME = "/workspace/.xiaole-dsh"

    fun hostHome(workspace: File): File = File(workspace, ".xiaole-dsh")

    fun guestProfile(profileName: String): String = "$GUEST_HOME/profiles/$profileName"
}

internal class DshPluginRuntimeFactory(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun create(): DshPluginRuntime {
        val distribution = LinuxEnvironmentSettingsRepository.current(appContext)
        val backend = LinuxEnvironmentSettingsRepository.backend(appContext, distribution)
        val rootfs = LinuxEnvironmentPaths.rootfsDir(appContext, distribution, backend)
        val executionContext = TerminalExecutionContext(
            linuxEnvironment = distribution.terminalEnvironment,
            linuxRootfsPath = rootfs.absolutePath,
            capabilitySnapshot = loadEnvironmentCapabilitySnapshot(
                stateDirectory = File(appContext.filesDir, "environment-state"),
                distribution = distribution,
                backend = backend,
                rootfsPath = rootfs.absolutePath,
            ),
        )
        val store = DshPluginProfileStore(DshPluginRuntimePaths.hostHome(File(executionContext.linuxHostWorkspacePath)))
        return DshPluginRuntime(
            store = store,
            executor = LinuxDshPluginCommandExecutor(executionContext),
            dshHomePath = DshPluginRuntimePaths.GUEST_HOME,
        )
    }

    suspend fun ensureHost(): DshHostInstallResult {
        val distribution = LinuxEnvironmentSettingsRepository.current(appContext)
        val node = LinuxPackageProfileInstaller(
            context = appContext,
            distribution = distribution,
            profile = LinuxPackageProfiles.NODE,
        ).install()
        when (node) {
            PackageProfileInstallResult.AlreadyReady,
            PackageProfileInstallResult.Installed,
            -> Unit
            PackageProfileInstallResult.EnvironmentNotReady ->
                return DshHostInstallResult.EnvironmentNotReady(LinuxPackageProfiles.NODE.id)
            is PackageProfileInstallResult.DependencyMissing ->
                return DshHostInstallResult.DependencyMissing(LinuxPackageProfiles.NODE.id, node.profileId)
            is PackageProfileInstallResult.Failed ->
                return DshHostInstallResult.Failed(LinuxPackageProfiles.NODE.id, node.stage.name)
        }

        val dsh = LinuxPackageProfileInstaller(
            context = appContext,
            distribution = distribution,
            profile = LinuxPackageProfiles.DSH,
        ).install()
        return when (dsh) {
            PackageProfileInstallResult.AlreadyReady -> DshHostInstallResult.AlreadyReady
            PackageProfileInstallResult.Installed -> DshHostInstallResult.Installed
            PackageProfileInstallResult.EnvironmentNotReady ->
                DshHostInstallResult.EnvironmentNotReady(LinuxPackageProfiles.DSH.id)
            is PackageProfileInstallResult.DependencyMissing ->
                DshHostInstallResult.DependencyMissing(LinuxPackageProfiles.DSH.id, dsh.profileId)
            is PackageProfileInstallResult.Failed ->
                DshHostInstallResult.Failed(LinuxPackageProfiles.DSH.id, dsh.stage.name)
        }
    }
}
