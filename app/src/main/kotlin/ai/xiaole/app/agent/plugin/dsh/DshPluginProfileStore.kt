package ai.xiaole.app.agent.plugin.dsh

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal class DshPluginProfileException(
    override val message: String,
) : IllegalArgumentException(message)

internal data class DshInstalledPlugin(
    val name: String,
    val version: String,
    val source: String,
    val enabled: Boolean,
    val hasBundle: Boolean,
    val hasClient: Boolean,
    val description: String = "",
    val nodeRequirement: String? = null,
    val bundleFiles: List<String> = emptyList(),
    val clientPlatform: String? = null,
    val clientEntry: String? = null,
    val clientInjects: List<String> = emptyList(),
)

internal class DshPluginProfileStore(
    root: File,
) {
    private val lock = Any()
    private val canonicalRoot = root.canonicalFile
    private val registryFile = File(canonicalRoot, REGISTRY_FILE_NAME)

    init {
        if (Files.isSymbolicLink(canonicalRoot.toPath())) {
            throw DshPluginProfileException("DSH plugin root cannot be a symbolic link")
        }
        require(canonicalRoot.mkdirs() || canonicalRoot.isDirectory) {
            "Cannot create DSH plugin root"
        }
    }

    fun profileDirectory(profileName: String): File = synchronized(lock) {
        val safeName = validateProfileName(profileName)
        val directory = File(canonicalRoot, "profiles/$safeName").canonicalFile
        if (!directory.toPath().startsWith(canonicalRoot.toPath())) {
            throw DshPluginProfileException("DSH profile escapes private root")
        }
        require(directory.mkdirs() || directory.isDirectory) {
            "Cannot create DSH profile directory"
        }
        directory
    }

    fun listInstalled(profileName: String): List<DshInstalledPlugin> = synchronized(lock) {
        profileDirectory(profileName)
        readState().optJSONObject("profiles")
            ?.optJSONObject(profileName)
            ?.optJSONArray("plugins")
            ?.toInstalledPlugins()
            .orEmpty()
    }

    fun recordInstalled(
        profileName: String,
        manifest: DshPluginManifest,
        source: String,
        enabled: Boolean = true,
    ) = synchronized(lock) {
        requireNonBlank(source, "plugin source")
        profileDirectory(profileName)
        val state = readState()
        val profiles = state.optJSONObject("profiles") ?: JSONObject().also { state.put("profiles", it) }
        val profile = profiles.optJSONObject(profileName) ?: JSONObject().also { profiles.put(profileName, it) }
        val plugins = profile.optJSONArray("plugins") ?: JSONArray().also { profile.put("plugins", it) }
        val next = DshInstalledPlugin(
            name = manifest.name,
            version = manifest.version,
            source = source,
            enabled = enabled,
            hasBundle = manifest.bundle != null,
            hasClient = manifest.client != null,
            description = manifest.description,
            nodeRequirement = manifest.nodeRequirement,
            bundleFiles = manifest.bundle?.patchFiles.orEmpty(),
            clientPlatform = manifest.client?.platform,
            clientEntry = manifest.client?.entry,
            clientInjects = manifest.client?.inject.orEmpty(),
        )
        replacePlugin(plugins, next)
        writeState(state)
    }

    fun setEnabled(profileName: String, pluginName: String, enabled: Boolean) = synchronized(lock) {
        profileDirectory(profileName)
        val state = readState()
        val profile = state.optJSONObject("profiles")?.optJSONObject(profileName)
            ?: throw DshPluginProfileException("DSH profile not found: $profileName")
        val plugins = profile.optJSONArray("plugins")
            ?: throw DshPluginProfileException("DSH plugin is not installed: $pluginName")
        val index = findPluginIndex(plugins, pluginName)
        if (index < 0) throw DshPluginProfileException("DSH plugin is not installed: $pluginName")
        plugins.put(index, plugins.optJSONObject(index)!!.put("enabled", enabled))
        writeState(state)
    }

    fun remove(profileName: String, pluginName: String) = synchronized(lock) {
        profileDirectory(profileName)
        val state = readState()
        val profile = state.optJSONObject("profiles")?.optJSONObject(profileName) ?: return@synchronized
        val plugins = profile.optJSONArray("plugins") ?: return@synchronized
        val index = findPluginIndex(plugins, pluginName)
        if (index >= 0) {
            plugins.remove(index)
            writeState(state)
        }
    }

    private fun readState(): JSONObject {
        if (!registryFile.isFile || Files.isSymbolicLink(registryFile.toPath())) return JSONObject()
        val text = runCatching { registryFile.readText(StandardCharsets.UTF_8) }.getOrElse {
            throw DshPluginProfileException("Cannot read DSH plugin registry")
        }
        return runCatching { JSONObject(text) }.getOrElse {
            throw DshPluginProfileException("DSH plugin registry is corrupt")
        }
    }

    private fun writeState(state: JSONObject) {
        val temporary = File(canonicalRoot, ".${registryFile.name}.${UUID.randomUUID()}.tmp")
        try {
            temporary.writeText(state.toString(), StandardCharsets.UTF_8)
            if (registryFile.exists() && Files.isSymbolicLink(registryFile.toPath())) {
                throw DshPluginProfileException("DSH plugin registry cannot be a symbolic link")
            }
            if (!temporary.renameTo(registryFile)) {
                throw DshPluginProfileException("Cannot commit DSH plugin registry")
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun replacePlugin(plugins: JSONArray, replacement: DshInstalledPlugin) {
        val index = findPluginIndex(plugins, replacement.name)
        val json = JSONObject()
            .put("name", replacement.name)
            .put("version", replacement.version)
            .put("source", replacement.source)
            .put("enabled", replacement.enabled)
            .put("has_bundle", replacement.hasBundle)
            .put("has_client", replacement.hasClient)
            .put("description", replacement.description)
            .putOpt("node_requirement", replacement.nodeRequirement)
            .put("bundle_files", JSONArray(replacement.bundleFiles))
            .putOpt("client_platform", replacement.clientPlatform)
            .putOpt("client_entry", replacement.clientEntry)
            .put("client_injects", JSONArray(replacement.clientInjects))
        if (index >= 0) plugins.put(index, json) else plugins.put(json)
    }

    private fun findPluginIndex(plugins: JSONArray, name: String): Int {
        for (index in 0 until plugins.length()) {
            if (plugins.optJSONObject(index)?.optString("name") == name) return index
        }
        return -1
    }

    private fun validateProfileName(profileName: String): String {
        if (!PROFILE_NAME.matches(profileName)) {
            throw DshPluginProfileException("Invalid DSH profile name")
        }
        return profileName
    }

    private fun requireNonBlank(value: String, label: String) {
        if (value.trim().isEmpty()) throw DshPluginProfileException("$label must not be blank")
    }

    private companion object {
        const val REGISTRY_FILE_NAME = "registry.json"
        val PROFILE_NAME = Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")
    }
}

private fun JSONArray.toInstalledPlugins(): List<DshInstalledPlugin> = buildList {
    for (index in 0 until length()) {
        val item = optJSONObject(index) ?: continue
        val name = item.optString("name").trim()
        val version = item.optString("version").trim()
        if (name.isEmpty() || version.isEmpty()) continue
        add(
            DshInstalledPlugin(
                name = name,
                version = version,
                source = item.optString("source"),
                enabled = item.optBoolean("enabled", true),
                hasBundle = item.optBoolean("has_bundle", false),
                hasClient = item.optBoolean("has_client", false),
                description = item.optString("description"),
                nodeRequirement = item.optString("node_requirement").takeIf { it.isNotBlank() },
                bundleFiles = item.optJSONArray("bundle_files").toStringList(),
                clientPlatform = item.optString("client_platform").takeIf { it.isNotBlank() },
                clientEntry = item.optString("client_entry").takeIf { it.isNotBlank() },
                clientInjects = item.optJSONArray("client_injects").toStringList(),
            ),
        )
    }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            optString(index).trim().takeIf { it.isNotEmpty() }?.let(::add)
        }
    }
}
