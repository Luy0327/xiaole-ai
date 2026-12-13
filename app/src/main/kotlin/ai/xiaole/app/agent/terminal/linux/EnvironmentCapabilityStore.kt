package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

internal class EnvironmentCapabilityStore(
    private val stateDirectory: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun resolveKey(
        distribution: LinuxDistribution,
        backend: LinuxExecutionBackend,
        rootfsPath: String,
    ): EnvironmentKey {
        require(rootfsPath.isNotBlank())
        val identityFile = identityFile(distribution, backend, rootfsPath)
        synchronized(lockFor(identityFile)) {
            val installationId = runCatching {
                val record = JSONObject(identityFile.readText())
                require(record.getString("distribution") == distribution.wireName)
                require(record.getString("backend") == backend.wireName)
                require(record.getString("rootfsPath") == rootfsPath)
                record.getString("installationId")
            }.getOrNull() ?: UUID.randomUUID().toString().also { id ->
                writeAtomically(identityFile, identityJson(distribution, backend, rootfsPath, id).toString())
            }
            return EnvironmentKey(distribution, backend, rootfsPath, installationId)
        }
    }

    fun rotateInstallation(key: EnvironmentKey): EnvironmentKey {
        val rotated = key.copy(installationId = UUID.randomUUID().toString())
        val identityFile = identityFile(key.distribution, key.backend, key.rootfsPath)
        synchronized(lockFor(identityFile)) {
            writeAtomically(
                identityFile,
                identityJson(rotated.distribution, rotated.backend, rotated.rootfsPath, rotated.installationId).toString(),
            )
        }
        return rotated
    }

    fun read(key: EnvironmentKey): EnvironmentSnapshot {
        val file = recordFile(key)
        synchronized(lockFor(file)) {
            if (!file.exists()) return EnvironmentSnapshot(key, emptyList(), capturedAt = 0L, recordIssue = NOT_REGISTERED)
            return runCatching {
                val record = JSONObject(file.readText())
                require(record.getInt("schemaVersion") == SCHEMA_VERSION)
                val storedKey = readKey(record.getJSONObject("key"))
                require(storedKey == key)
                val componentArray = record.getJSONArray("components")
                val components = buildList {
                    for (index in 0 until componentArray.length()) {
                        add(readComponent(componentArray.getJSONObject(index)))
                    }
                }
                require(components.map { it.componentId }.distinct().size == components.size)
                components.forEach(::validateComponent)
                EnvironmentSnapshot(
                    key = key,
                    components = components,
                    capturedAt = record.getLong("capturedAt"),
                )
            }.getOrElse {
                EnvironmentSnapshot(key, emptyList(), capturedAt = 0L, recordIssue = RECORD_CORRUPT)
            }
        }
    }

    fun write(snapshot: EnvironmentSnapshot) {
        require(snapshot.recordIssue == null) { "cannot persist a snapshot with a record issue" }
        require(snapshot.components.map { it.componentId }.distinct().size == snapshot.components.size)
        snapshot.components.forEach(::validateComponent)
        val file = recordFile(snapshot.key)
        synchronized(lockFor(file)) {
            val encoded = JSONObject()
                .put("schemaVersion", SCHEMA_VERSION)
                .put("key", keyJson(snapshot.key))
                .put("capturedAt", snapshot.capturedAt)
                .put("components", JSONArray().also { array -> snapshot.components.forEach { array.put(componentJson(it)) } })
            writeAtomically(file, encoded.toString())
        }
    }

    fun readOrRegisterLegacy(
        key: EnvironmentKey,
        readInstalled: () -> List<LegacyInstalledComponent>,
    ): EnvironmentSnapshot {
        val existing = read(key)
        if (existing.recordIssue != NOT_REGISTERED) return existing
        val legacy = readInstalled()
        if (legacy.isEmpty()) return existing
        return registerLegacy(key, legacy)
    }

    fun registerLegacy(key: EnvironmentKey, installed: List<LegacyInstalledComponent>): EnvironmentSnapshot {
        val file = recordFile(key)
        synchronized(lockFor(file)) {
            val existing = read(key)
            if ((existing.recordIssue != null && existing.recordIssue != NOT_REGISTERED) || existing.components.isNotEmpty()) return existing
            val snapshot = EnvironmentSnapshot(
                key = key,
                components = installed.distinctBy { it.componentId }.map { component ->
                    ComponentCapability(
                        componentId = component.componentId,
                        revision = component.revision,
                        version = component.version,
                        installState = ComponentInstallState.INSTALLED,
                        checkState = ComponentCheckState.NOT_CHECKED,
                    )
                },
                capturedAt = clock(),
            )
            write(snapshot)
            return snapshot
        }
    }

    fun invalidate(key: EnvironmentKey, componentId: String, reasonCode: String): EnvironmentSnapshot {
        require(componentId.isNotBlank())
        require(reasonCode.isNotBlank())
        val file = recordFile(key)
        synchronized(lockFor(file)) {
            val existing = read(key)
            if (existing.recordIssue != null && existing.recordIssue != NOT_REGISTERED) return existing
            val component = existing.components.firstOrNull { it.componentId == componentId }
            val updated = if (component == null) {
                existing.components + ComponentCapability(
                    componentId = componentId,
                    revision = 0,
                    version = null,
                    installState = ComponentInstallState.ABSENT,
                    checkState = ComponentCheckState.NOT_CHECKED,
                    reasonCode = reasonCode,
                )
            } else {
                existing.components.map {
                    if (it.componentId == componentId) it.copy(
                        checkState = ComponentCheckState.STALE,
                        checkedAt = null,
                        reasonCode = reasonCode,
                    ) else it
                }
            }
            return existing.copy(components = updated, capturedAt = clock(), recordIssue = null).also(::write)
        }
    }

    internal fun recordFile(key: EnvironmentKey): File = File(recordsDirectory(), "${digest(keyMaterial(key))}.json")

    private fun identityFile(
        distribution: LinuxDistribution,
        backend: LinuxExecutionBackend,
        rootfsPath: String,
    ): File = File(
        identitiesDirectory(),
        "${digest(listOf(distribution.wireName, backend.wireName, rootfsPath).joinToString("\u0000"))}.json",
    )

    private fun identitiesDirectory(): File = File(stateDirectory, "installations")

    private fun recordsDirectory(): File = File(stateDirectory, "records")

    private fun identityJson(
        distribution: LinuxDistribution,
        backend: LinuxExecutionBackend,
        rootfsPath: String,
        installationId: String,
    ): JSONObject = JSONObject()
        .put("distribution", distribution.wireName)
        .put("backend", backend.wireName)
        .put("rootfsPath", rootfsPath)
        .put("installationId", installationId)

    private fun keyJson(key: EnvironmentKey): JSONObject = JSONObject()
        .put("distribution", key.distribution.wireName)
        .put("backend", key.backend.wireName)
        .put("rootfsPath", key.rootfsPath)
        .put("installationId", key.installationId)

    private fun readKey(json: JSONObject): EnvironmentKey = EnvironmentKey(
        distribution = enumByWireName(json.getString("distribution"), LinuxDistribution.entries.toList()) { it.wireName },
        backend = enumByWireName(json.getString("backend"), LinuxExecutionBackend.entries.toList()) { it.wireName },
        rootfsPath = json.getString("rootfsPath"),
        installationId = json.getString("installationId"),
    )

    private fun validateComponent(component: ComponentCapability) {
        require(component.componentId.isNotBlank())
        require(component.revision >= 0)
        require(component.checks.all { it.id.isNotBlank() && it.summary.isNotBlank() })
        require(component.checks.map { it.id }.distinct().size == component.checks.size)
        when (component.checkState) {
            ComponentCheckState.NOT_CHECKED -> require(component.checkedAt == null)
            ComponentCheckState.PASSED -> {
                require(component.installState == ComponentInstallState.INSTALLED)
                require(component.checkedAt != null)
                require(component.checks.isNotEmpty() && component.checks.all { it.passed })
            }
            ComponentCheckState.FAILED -> {
                require(component.checkedAt != null)
                require(component.reasonCode != null)
                require(component.checks.isNotEmpty() && component.checks.any { !it.passed })
            }
            ComponentCheckState.STALE -> require(component.checkedAt == null)
            ComponentCheckState.UNSUPPORTED -> require(component.checkedAt != null)
        }
    }

    private fun componentJson(component: ComponentCapability): JSONObject = JSONObject()
        .put("componentId", component.componentId)
        .put("revision", component.revision)
        .put("version", component.version ?: JSONObject.NULL)
        .put("installState", component.installState.name)
        .put("checkState", component.checkState.name)
        .put("checkedAt", component.checkedAt ?: JSONObject.NULL)
        .put("reasonCode", component.reasonCode ?: JSONObject.NULL)
        .put("checks", JSONArray().also { array -> component.checks.forEach { array.put(checkJson(it)) } })

    private fun readComponent(json: JSONObject): ComponentCapability {
        val checks = json.optJSONArray("checks") ?: JSONArray()
        return ComponentCapability(
            componentId = json.getString("componentId"),
            revision = json.getInt("revision"),
            version = json.optNullableString("version"),
            installState = enumValue(json.getString("installState")),
            checkState = enumValue(json.getString("checkState")),
            checkedAt = json.optNullableLong("checkedAt"),
            reasonCode = json.optNullableString("reasonCode"),
            checks = buildList {
                for (index in 0 until checks.length()) add(readCheck(checks.getJSONObject(index)))
            },
        )
    }

    private fun checkJson(check: CapabilityCheck): JSONObject = JSONObject()
        .put("id", check.id)
        .put("passed", check.passed)
        .put("code", check.code ?: JSONObject.NULL)
        .put("summary", check.summary)

    private fun readCheck(json: JSONObject): CapabilityCheck = CapabilityCheck(
        id = json.getString("id"),
        passed = json.getBoolean("passed"),
        code = json.optNullableString("code"),
        summary = json.getString("summary"),
    )

    private fun writeAtomically(target: File, content: String) {
        val parent = target.parentFile ?: error("record parent is missing")
        if (!parent.exists() && !parent.mkdirs()) error("record directory is unavailable")
        val temporary = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            java.nio.file.Files.move(
                temporary.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun keyMaterial(key: EnvironmentKey): String =
        listOf(key.distribution.wireName, key.backend.wireName, key.rootfsPath, key.installationId).joinToString("\u0000")

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        enumValues<T>().firstOrNull { it.name == value } ?: error("unknown enum value")

    private fun <T> enumByWireName(value: String, values: List<T>, wireName: (T) -> String): T =
        values.firstOrNull { wireName(it) == value } ?: error("unknown wire value")

    private fun digest(value: String): String = MessageDigestHolder.digest(value)

    private fun lockFor(file: File): Any = locks.computeIfAbsent(file.absolutePath) { Any() }

    companion object {
        const val RECORD_CORRUPT = "CAPABILITY_RECORD_CORRUPT"
        const val NOT_REGISTERED = "CAPABILITY_NOT_REGISTERED"
        private const val SCHEMA_VERSION = 1
        private val locks = ConcurrentHashMap<String, Any>()
    }
}

private object MessageDigestHolder {
    fun digest(value: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
}

private fun JSONObject.optNullableString(name: String): String? =
    if (!has(name) || isNull(name)) null else getString(name)

private fun JSONObject.optNullableLong(name: String): Long? =
    if (!has(name) || isNull(name)) null else getLong(name)

internal fun loadEnvironmentCapabilitySnapshot(
    stateDirectory: File,
    distribution: LinuxDistribution,
    backend: LinuxExecutionBackend,
    rootfsPath: String,
): EnvironmentSnapshot {
    val store = EnvironmentCapabilityStore(stateDirectory)
    val key = store.resolveKey(distribution, backend, rootfsPath)
    return store.readOrRegisterLegacy(key) {
        if (backend != LinuxExecutionBackend.PROOT) return@readOrRegisterLegacy emptyList()
        val rootfs = File(rootfsPath)
        if (!LinuxEnvironmentPaths.rootfsReady(rootfsPath)) return@readOrRegisterLegacy emptyList()
        val installed = buildList {
            val baseVersion = runCatching {
                File(rootfs, LinuxEnvironmentPaths.READY_MARKER).useLines { lines ->
                    lines.firstOrNull { it.startsWith("version=") }?.substringAfter('=')?.trim()
                }
            }.getOrNull()
            add(LegacyInstalledComponent("base", revision = 1, version = baseVersion))
            if (AlpineEnvironmentPaths.commonToolsReady(rootfsPath)) {
                add(LegacyInstalledComponent("common_tools", AlpineEnvironmentPaths.TOOLSET_REVISION, "toolset-${AlpineEnvironmentPaths.TOOLSET_REVISION}"))
            }
            LinuxPackageProfiles.ALL.forEach { profile ->
                if (linuxPackageProfileReady(rootfs, profile)) {
                    add(LegacyInstalledComponent(profile.id, profile.revision, "profile-${profile.revision}"))
                }
            }
            if (linuxApkAnalysisReady(rootfs)) {
                add(LegacyInstalledComponent("apk_analysis", AlpineEnvironmentPaths.APK_ANALYSIS_REVISION, "profile-${AlpineEnvironmentPaths.APK_ANALYSIS_REVISION}"))
            }
        }
        installed
    }
}

internal fun rotateEnvironmentInstallation(
    stateDirectory: File,
    distribution: LinuxDistribution,
    backend: LinuxExecutionBackend,
    rootfsPath: String,
): EnvironmentKey {
    val store = EnvironmentCapabilityStore(stateDirectory)
    return store.rotateInstallation(store.resolveKey(distribution, backend, rootfsPath))
}
