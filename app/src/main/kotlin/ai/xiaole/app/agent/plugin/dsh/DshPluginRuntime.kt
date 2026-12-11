package ai.xiaole.app.agent.plugin.dsh

import ai.xiaole.app.agent.terminal.ShellProcessSupervisor
import ai.xiaole.app.agent.terminal.TerminalExecutionContext
import ai.xiaole.app.agent.terminal.runOneShotShell
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class DshPluginCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

internal interface DshPluginProcessHandle {
    val isAlive: Boolean
    fun stop()
}

internal interface DshPluginCommandExecutor {
    suspend fun execute(plan: DshPluginCommandPlan): DshPluginCommandResult
    fun start(plan: DshPluginCommandPlan): DshPluginProcessHandle?
}

internal data class DshPluginActionResult(
    val ok: Boolean,
    val message: String = "",
    val output: String = "",
    val plugin: DshInstalledPlugin? = null,
)

internal class DshPluginRuntime(
    private val store: DshPluginProfileStore,
    private val executor: DshPluginCommandExecutor,
    private val dshHomePath: String,
    private val manifestEditor: DshPluginProfileManifestEditor = DshPluginProfileManifestEditor(),
    private val manifestParser: DshPluginManifestParser = DshPluginManifestParser(supportedNodeMajor = 26),
    private val profileDirectoryOverride: ((String) -> File)? = null,
) {
    suspend fun install(
        profileName: String,
        source: String,
        manifest: DshPluginManifest? = null,
    ): DshPluginActionResult {
        val profileDirectory = profileDirectory(profileName)
        val result = executor.execute(
            DshPluginCommandBuilder.install(
                profileName = profileName,
                dshHomePath = dshHomePath,
                profileDirectoryPath = guestProfileDirectory(profileName),
                source = source,
            ),
        )
        if (result.exitCode != 0) return result.failure()
        val plugin = if (manifest != null) {
            store.recordInstalled(profileName, manifest, source)
            store.listInstalled(profileName).firstOrNull { row -> row.name == manifest.name }
        } else {
            refreshInstalled(profileName, source).firstOrNull()
        }
        return DshPluginActionResult(ok = true, output = result.stdout, plugin = plugin)
    }

    suspend fun remove(profileName: String, packageName: String): DshPluginActionResult {
        val result = executor.execute(
            DshPluginCommandBuilder.remove(
                profileName = profileName,
                dshHomePath = dshHomePath,
                profileDirectoryPath = guestProfileDirectory(profileName),
                packageName = packageName,
            ),
        )
        if (result.exitCode != 0) return result.failure()
        store.remove(profileName, packageName)
        return DshPluginActionResult(ok = true, output = result.stdout)
    }

    fun setEnabled(profileName: String, packageName: String, enabled: Boolean): DshPluginActionResult {
        return runCatching {
            val changed = manifestEditor.setBundleEnabled(profileDirectory(profileName), packageName, enabled)
            store.setEnabled(profileName, packageName, enabled)
            DshPluginActionResult(ok = true, message = if (changed) "updated" else "unchanged")
        }.getOrElse { failure ->
            DshPluginActionResult(ok = false, message = failure.message ?: "Cannot update DSH plugin")
        }
    }

    fun listInstalled(profileName: String): List<DshInstalledPlugin> = store.listInstalled(profileName)

    fun refreshInstalled(profileName: String, source: String = "dsh-profile"): List<DshInstalledPlugin> {
        val profileDirectory = profileDirectory(profileName)
        val profileManifest = File(profileDirectory, "package.json")
        if (!profileManifest.isFile) return store.listInstalled(profileName)
        val profileJson = runCatching { JSONObject(profileManifest.readText()) }
            .getOrElse { return store.listInstalled(profileName) }
        val bundles = profileJson.optJSONObject("dsh")
            ?.optJSONObject("profile")
            ?.optJSONArray("bundles")
            .orEmptyStrings()
        val dependencies = sequenceOf("dependencies", "optionalDependencies")
            .flatMap { field -> profileJson.optJSONObject(field).orEmptyKeys().asSequence() }
            .toSet()
        val candidates = (bundles + dependencies).distinct()
        val existingByName = store.listInstalled(profileName).associateBy { it.name }
        candidates.forEach { packageName ->
            if (!PACKAGE_NAME.matches(packageName)) return@forEach
            val packageDirectory = File(profileDirectory, "node_modules/$packageName")
            val parsed = runCatching { manifestParser.parse(packageDirectory) }.getOrNull() ?: return@forEach
            val persistedSource = existingByName[packageName]?.source
                ?.takeIf { source == "dsh-profile" }
                ?: source
            store.recordInstalled(profileName, parsed, persistedSource, enabled = packageName in bundles)
        }
        return store.listInstalled(profileName)
    }

    fun start(profileName: String): DshPluginProcessHandle? = executor.start(
        DshPluginCommandBuilder.start(
            profileName = profileName,
            dshHomePath = dshHomePath,
            profileDirectoryPath = guestProfileDirectory(profileName),
        ),
    )

    private fun profileDirectory(profileName: String): File =
        profileDirectoryOverride?.invoke(profileName) ?: store.profileDirectory(profileName)

    private fun guestProfileDirectory(profileName: String): String =
        "$dshHomePath/profiles/$profileName"

    private fun DshPluginCommandResult.failure(): DshPluginActionResult =
        DshPluginActionResult(
            ok = false,
            message = if (stderr.isNotBlank()) stderr else "DSH plugin command failed",
            output = stdout,
        )

    private companion object {
        val PACKAGE_NAME = Regex("(?:@[A-Za-z0-9._-]+/)?[A-Za-z0-9._-]+")
    }
}

private fun org.json.JSONArray?.orEmptyStrings(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            val value = optString(index).trim()
            if (value.isNotEmpty()) add(value)
        }
    }
}

private fun JSONObject?.orEmptyKeys(): List<String> = this?.keys()?.asSequence()?.toList().orEmpty()

internal class LinuxDshPluginCommandExecutor(
    private val executionContext: TerminalExecutionContext,
    private val processSupervisor: ShellProcessSupervisor = ShellProcessSupervisor(),
    private val timeoutSeconds: Long = 600,
) : DshPluginCommandExecutor, AutoCloseable {
    override suspend fun execute(plan: DshPluginCommandPlan): DshPluginCommandResult = withContext(Dispatchers.IO) {
        val result = runOneShotShell(
            processSupervisor = processSupervisor,
            identity = executionContext.linuxIdentity,
            command = plan.command,
            timeoutSeconds = timeoutSeconds,
            environment = executionContext.linuxEnvironment,
            linuxRootfsPath = executionContext.linuxRootfsPath,
            linuxSharedMounts = executionContext.sharedMounts,
            maxOutputBytes = MAX_OUTPUT_BYTES,
        )
        DshPluginCommandResult(
            exitCode = result.exitCode,
            stdout = result.output.decodeToString(),
            stderr = result.stderr.decodeToString(),
        )
    }

    override fun start(plan: DshPluginCommandPlan): DshPluginProcessHandle? {
        val process = processSupervisor.startShellProcess(
            identity = executionContext.linuxIdentity,
            command = plan.command,
            mergeStderr = false,
            environment = executionContext.linuxEnvironment,
            linuxRootfsPath = executionContext.linuxRootfsPath,
            linuxSharedMounts = executionContext.sharedMounts,
        ) ?: return null
        return object : DshPluginProcessHandle {
            override val isAlive: Boolean
                get() = process.isAlive

            override fun stop() {
                processSupervisor.terminateAndReap(process)
                processSupervisor.unregisterProcess(process)
            }
        }
    }

    override fun close() {
        processSupervisor.beginClosing()
        processSupervisor.takeRemainingProcesses().forEach { process ->
            processSupervisor.terminateAndReap(process)
            processSupervisor.unregisterProcess(process)
        }
    }

    private companion object {
        const val MAX_OUTPUT_BYTES = 256 * 1024
    }
}
