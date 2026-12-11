package ai.xiaole.app.data.dsh

import android.content.Context
import ai.xiaole.app.agent.plugin.dsh.DshHostInstallResult
import ai.xiaole.app.agent.plugin.dsh.DshPluginManifest as AgentManifest
import ai.xiaole.app.agent.plugin.dsh.DshPluginManifestErrorCode as AgentManifestErrorCode
import ai.xiaole.app.agent.plugin.dsh.DshPluginManifestException as AgentManifestException
import ai.xiaole.app.agent.plugin.dsh.DshPluginManifestParser as AgentManifestParser
import ai.xiaole.app.agent.plugin.dsh.DshPluginRuntime as AgentRuntime
import ai.xiaole.app.agent.plugin.dsh.DshPluginRuntimeFactory as AgentRuntimeFactory
import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.linux.LinuxEnvironmentPaths
import ai.xiaole.app.agent.terminal.linux.LinuxPackageProfiles
import ai.xiaole.app.agent.terminal.linux.PinnedLinuxToolArtifacts
import ai.xiaole.app.agent.terminal.linux.linuxPackageProfileReady
import ai.xiaole.app.data.repository.LinuxEnvironmentSettingsRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidDshPluginRuntimeFactory(
    context: Context,
) : DshPluginRuntimeFactory {
    private val appContext = context.applicationContext
    private val agentFactory = AgentRuntimeFactory(appContext)

    override fun create(): DshPluginRuntime = AndroidDshPluginRuntime(
        context = appContext,
        agentFactory = agentFactory,
        agentRuntime = agentFactory.create(),
    )

    override suspend fun ensureHost(): DshHostEnsureResult = agentFactory.ensureHost().toApiResult()
}

private class AndroidDshPluginRuntime(
    private val context: Context,
    private val agentFactory: AgentRuntimeFactory,
    private val agentRuntime: AgentRuntime,
) : DshPluginRuntime {
    private val parser = AgentManifestParser(supportedNodeMajor = 26)

    override suspend fun ensureHost(): DshHostEnsureResult = agentFactory.ensureHost().toApiResult()

    override suspend fun getHostStatus(): DshHostStatusInfo = withContext(Dispatchers.IO) {
        val distribution = LinuxEnvironmentSettingsRepository.current(context)
        val rootfs = LinuxEnvironmentPaths.rootfsDir(context, distribution)
        val linuxReady = LinuxEnvironmentPaths.rootfsReady(rootfs.absolutePath)
        val nodeReady = linuxReady && linuxPackageProfileReady(rootfs, LinuxPackageProfiles.NODE)
        val dshReady = linuxReady && linuxPackageProfileReady(rootfs, LinuxPackageProfiles.DSH)
        val backend = LinuxEnvironmentPaths.backendOf(rootfs.absolutePath)
        DshHostStatusInfo(
            isReady = dshReady,
            linuxDistribution = distribution.displayName(),
            executionBoundary = backend.displayName(),
            nodeInstalled = nodeReady,
            dshInstalled = dshReady,
            nodeVersion = PinnedLinuxToolArtifacts.NODE_VERSION.takeIf { nodeReady },
            dshVersion = LinuxPackageProfiles.DSH_CLI_VERSION.takeIf { dshReady },
            pnpmVersion = LinuxPackageProfiles.DSH_PNPM_VERSION.takeIf { dshReady },
        )
    }

    override suspend fun getInstalledPlugins(profileName: String): List<DshInstalledPlugin> = withContext(Dispatchers.IO) {
        agentRuntime.refreshInstalled(profileName).map(::toApiPlugin)
    }

    override suspend fun install(profileName: String, source: String, manifest: DshPluginManifest?) {
        val result = agentRuntime.install(profileName, source)
        if (!result.ok) throw IllegalStateException(result.message.ifBlank { "DSH plugin installation failed" })
    }

    override suspend fun remove(profileName: String, packageName: String) {
        val result = agentRuntime.remove(profileName, packageName)
        if (!result.ok) throw IllegalStateException(result.message.ifBlank { "DSH plugin removal failed" })
    }

    override suspend fun setEnabled(profileName: String, packageName: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val result = agentRuntime.setEnabled(profileName, packageName, enabled)
        if (!result.ok) throw IllegalStateException(result.message.ifBlank { "DSH plugin state update failed" })
    }

    override suspend fun refreshInstalled(profileName: String, source: String) = withContext(Dispatchers.IO) {
        agentRuntime.refreshInstalled(profileName, source)
        Unit
    }

    override suspend fun start(profileName: String): DshPluginProcessHandle {
        val handle = agentRuntime.start(profileName)
            ?: throw IllegalStateException("Unable to start DSH profile: $profileName")
        return AndroidDshPluginProcessHandle(profileName, handle)
    }

    override suspend fun parseManifest(packageRoot: String): DshPluginManifestResult = withContext(Dispatchers.IO) {
        try {
            DshPluginManifestResult.Success(parser.parse(File(packageRoot).canonicalFile).toApiManifest())
        } catch (failure: AgentManifestException) {
            DshPluginManifestResult.Error(failure.code.toApiCode(), failure.message)
        } catch (failure: Exception) {
            DshPluginManifestResult.Error(
                DshPluginManifestErrorCode.INVALID_PACKAGE,
                failure.message ?: "Invalid DSH plugin package",
            )
        }
    }

    private fun toApiPlugin(
        plugin: ai.xiaole.app.agent.plugin.dsh.DshInstalledPlugin,
    ): DshInstalledPlugin = DshInstalledPlugin(
        packageName = plugin.name,
        name = plugin.name,
        version = plugin.version,
        description = plugin.description,
        source = plugin.source,
        enabled = plugin.enabled,
        hasBundle = plugin.hasBundle,
        hasClient = plugin.hasClient,
        nodeEngine = plugin.nodeRequirement,
        bundleFiles = plugin.bundleFiles,
        clientPlatform = plugin.clientPlatform,
        clientEntry = plugin.clientEntry,
        clientInjects = plugin.clientInjects,
    )
}

private class AndroidDshPluginProcessHandle(
    override val profile: String,
    private val delegate: ai.xiaole.app.agent.plugin.dsh.DshPluginProcessHandle,
) : DshPluginProcessHandle {
    override val startedAt: Long = System.currentTimeMillis()
    override val isAlive: Boolean
        get() = delegate.isAlive

    override suspend fun stop() = delegate.stop()
}

private fun DshHostInstallResult.toApiResult(): DshHostEnsureResult = when (this) {
    DshHostInstallResult.AlreadyReady -> DshHostEnsureResult.AlreadyReady
    DshHostInstallResult.Installed -> DshHostEnsureResult.Installed
    is DshHostInstallResult.EnvironmentNotReady -> DshHostEnsureResult.EnvironmentNotReady(
        "Linux 环境尚未安装：$profileId",
    )
    is DshHostInstallResult.DependencyMissing -> DshHostEnsureResult.DependencyMissing(listOf(dependencyId))
    is DshHostInstallResult.Failed -> DshHostEnsureResult.Failed(
        profile = profileId,
        stage = stage,
        error = "Linux profile 安装失败",
    )
}

private fun AgentManifest.toApiManifest(): DshPluginManifest = DshPluginManifest(
    name = name,
    version = version,
    description = description,
    nodeEngine = nodeRequirement,
    hasBundle = bundle != null,
    hasClient = client != null,
    bundleFiles = bundle?.patchFiles.orEmpty(),
    clientPlatform = client?.platform,
    clientEntry = client?.entry,
    clientInjects = client?.inject.orEmpty(),
)

private fun AgentManifestErrorCode.toApiCode(): DshPluginManifestErrorCode = when (this) {
    AgentManifestErrorCode.INVALID_PACKAGE -> DshPluginManifestErrorCode.INVALID_PACKAGE
    AgentManifestErrorCode.MISSING_FIELD -> DshPluginManifestErrorCode.MISSING_FIELD
    AgentManifestErrorCode.MISSING_DSH_DECLARATION -> DshPluginManifestErrorCode.MISSING_DSH_DECLARATION
    AgentManifestErrorCode.INVALID_DSH_DECLARATION -> DshPluginManifestErrorCode.INVALID_DSH_DECLARATION
    AgentManifestErrorCode.ENTRY_NOT_FOUND -> DshPluginManifestErrorCode.ENTRY_NOT_FOUND
    AgentManifestErrorCode.UNSAFE_PATH -> DshPluginManifestErrorCode.UNSAFE_PATH
    AgentManifestErrorCode.UNSUPPORTED_NODE_ENGINE -> DshPluginManifestErrorCode.UNSUPPORTED_NODE_ENGINE
}

private fun LinuxDistribution.displayName(): String = wireName.replaceFirstChar(Char::uppercaseChar)

private fun LinuxExecutionBackend.displayName(): String = wireName.replaceFirstChar(Char::uppercaseChar)
