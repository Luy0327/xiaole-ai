package ai.xiaole.app.agent.terminal.linux
import ai.xiaole.app.agent.terminal.LinuxDistribution

import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import ai.xiaole.app.agent.terminal.TerminalEnvironment
import ai.xiaole.app.agent.terminal.shellQuote
import ai.xiaole.app.agent.terminal.terminalEnvironment
import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class ManagedActivationStage {
    STAGED,
    VERIFIED,
    ACTIVATING,
    COMMITTED,
    ROLLED_BACK,
}

internal data class ManagedActivationRecord(
    val key: EnvironmentKey,
    val componentId: String,
    val transactionId: String,
    val stage: ManagedActivationStage,
    val versionDir: String,
    val previousTarget: String?,
    val currentLink: String,
    val updatedAt: Long,
)

internal data class ActivationResult(
    val success: Boolean,
    val activeVersion: String?,
    val reasonCode: String?,
)

internal class ManagedActivationRecordStore(
    private val directory: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun read(key: EnvironmentKey, componentId: String): ManagedActivationRecord? {
        val file = fileFor(key, componentId)
        synchronized(lockFor(file)) {
            if (!file.isFile) return null
            return runCatching {
            val json = JSONObject(file.readText())
            require(json.getInt("schemaVersion") == SCHEMA_VERSION)
            val recordKey = json.getJSONObject("key")
            val record = ManagedActivationRecord(
                key = EnvironmentKey(
                    distribution = wireValue(recordKey.getString("distribution"), LinuxDistribution.entries.toList()) { it.wireName },
                    backend = wireValue(recordKey.getString("backend"), ai.xiaole.app.agent.terminal.LinuxExecutionBackend.entries.toList()) { it.wireName },
                    rootfsPath = recordKey.getString("rootfsPath"),
                    installationId = recordKey.getString("installationId"),
                ),
                componentId = json.getString("componentId"),
                transactionId = json.getString("transactionId"),
                stage = enumValue(json.getString("stage")),
                versionDir = json.getString("versionDir"),
                previousTarget = if (json.isNull("previousTarget")) null else json.getString("previousTarget"),
                currentLink = json.getString("currentLink"),
                updatedAt = json.getLong("updatedAt"),
            )
            require(record.key == key && record.componentId == componentId)
            record
            }.getOrNull()
        }
    }

    fun write(record: ManagedActivationRecord) {
        val file = fileFor(record.key, record.componentId)
        synchronized(lockFor(file)) {
        val parent = directory
        if (!parent.exists() && !parent.mkdirs()) error("activation record directory unavailable")
        val json = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("key", JSONObject()
                .put("distribution", record.key.distribution.wireName)
                .put("backend", record.key.backend.wireName)
                .put("rootfsPath", record.key.rootfsPath)
                .put("installationId", record.key.installationId))
            .put("componentId", record.componentId)
            .put("transactionId", record.transactionId)
            .put("stage", record.stage.name)
            .put("versionDir", record.versionDir)
            .put("previousTarget", record.previousTarget ?: JSONObject.NULL)
            .put("currentLink", record.currentLink)
            .put("updatedAt", clock())
        val temporary = File(parent, ".${file.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(json.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            java.nio.file.Files.move(
                temporary.toPath(), file.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        }
    }

    private fun fileFor(key: EnvironmentKey, componentId: String): File =
        File(directory, "${digest(key.toString() + "\u0000" + componentId)}.json")

    private inline fun <reified T> wireValue(value: String, candidates: List<T>, name: (T) -> String): T =
        candidates.firstOrNull { name(it) == value } ?: error("Unknown wire value")

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        enumValues<T>().firstOrNull { it.name == value } ?: error("Unknown enum value")

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun lockFor(file: File): Any = locks.computeIfAbsent(file.absolutePath) { Any() }

    companion object {
        private val locks = ConcurrentHashMap<String, Any>()
        private const val SCHEMA_VERSION = 1
    }
}

internal class ManagedComponentActivation(
    private val store: ManagedActivationRecordStore,
    private val inspectCurrent: suspend (EnvironmentKey, String, String) -> String?,
    private val activateCurrent: suspend (EnvironmentKey, String, String, String) -> Result<Unit>,
    private val restoreCurrent: suspend (EnvironmentKey, String, String, String?) -> Result<Unit>,
) {
    suspend fun activate(
        key: EnvironmentKey,
        componentId: String,
        versionDir: String,
        verify: suspend (String) -> Boolean,
    ): ActivationResult {
        val paths = validatePaths(key, componentId, versionDir)
            ?: return ActivationResult(false, null, INVALID_ACTIVATION_PATH)
        val record = ManagedActivationRecord(
            key = key,
            componentId = componentId,
            transactionId = UUID.randomUUID().toString(),
            stage = ManagedActivationStage.STAGED,
            versionDir = paths.versionDir,
            previousTarget = null,
            currentLink = paths.currentLink,
            updatedAt = System.currentTimeMillis(),
        )
        return try {
            val previous = inspectCurrent(key, componentId, paths.currentLink)
            if (!validPreviousTarget(paths.currentLink, previous)) {
                return ActivationResult(false, null, UNSUPPORTED_CURRENT_TARGET)
            }
            val staged = record.copy(previousTarget = previous)
            store.write(staged)
            if (!verify(paths.versionDir)) return ActivationResult(false, previous, VERIFICATION_FAILED)
            store.write(staged.copy(stage = ManagedActivationStage.VERIFIED))
            store.write(staged.copy(stage = ManagedActivationStage.ACTIVATING))
            val switched = try {
                activateCurrent(key, componentId, paths.currentLink, paths.versionDir)
            } catch (cancellation: CancellationException) {
                rollback(staged, SWITCH_FAILED)
                throw cancellation
            } catch (_: Exception) {
                return rollback(staged, SWITCH_FAILED)
            }
            switched.exceptionOrNull()?.let { failure ->
                if (failure is CancellationException) {
                    rollback(staged, SWITCH_FAILED)
                    throw failure
                }
            }
            if (switched.isFailure) return rollback(staged, SWITCH_FAILED)
            val activeVerified = try {
                verify(paths.currentLink)
            } catch (cancellation: CancellationException) {
                rollback(staged, ACTIVE_VERIFICATION_FAILED)
                throw cancellation
            } catch (_: Exception) {
                false
            }
            if (!activeVerified) return rollback(staged, ACTIVE_VERIFICATION_FAILED)
            try {
                store.write(staged.copy(stage = ManagedActivationStage.COMMITTED))
            } catch (_: Exception) {
                return rollback(staged, ACTIVATION_RECORD_OR_COMMAND_FAILED)
            }
            ActivationResult(true, version(paths.versionDir), null)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            ActivationResult(false, null, ACTIVATION_RECORD_OR_COMMAND_FAILED)
        }
    }

    suspend fun recover(
        key: EnvironmentKey,
        componentId: String,
        verify: suspend (String) -> Boolean = { false },
    ): ActivationResult {
        val record = store.read(key, componentId) ?: return ActivationResult(false, null, TRANSACTION_NOT_FOUND)
        val paths = validatePaths(key, componentId, record.versionDir)
            ?: return ActivationResult(false, null, INVALID_ACTIVATION_PATH)
        if (paths.currentLink != record.currentLink || !validPreviousTarget(record.currentLink, record.previousTarget)) {
            return ActivationResult(false, null, INVALID_ACTIVATION_PATH)
        }
        return try { when (record.stage) {
            ManagedActivationStage.COMMITTED -> ActivationResult(true, version(record.versionDir), null)
            ManagedActivationStage.ROLLED_BACK -> ActivationResult(false, record.previousTarget?.let(::version), ACTIVATION_ROLLED_BACK)
            ManagedActivationStage.STAGED -> ActivationResult(false, record.previousTarget?.let(::version), STAGED_NOT_VERIFIED)
            ManagedActivationStage.VERIFIED -> {
                if (!verify(record.versionDir)) rollback(record, VERIFICATION_FAILED)
                else {
                    store.write(record.copy(stage = ManagedActivationStage.ACTIVATING))
                    val switched = activateCurrent(key, componentId, record.currentLink, record.versionDir)
                    if (switched.isFailure || !verify(record.currentLink)) rollback(record, SWITCH_FAILED)
                    else {
                        store.write(record.copy(stage = ManagedActivationStage.COMMITTED))
                        ActivationResult(true, version(record.versionDir), null)
                    }
                }
            }
            ManagedActivationStage.ACTIVATING -> {
                val current = inspectCurrent(key, componentId, record.currentLink)
                if (current == record.versionDir && verify(record.currentLink)) {
                    store.write(record.copy(stage = ManagedActivationStage.COMMITTED))
                    ActivationResult(true, version(record.versionDir), null)
                } else rollback(record, ACTIVATION_ROLLED_BACK)
            }
        } } catch (cancellation: CancellationException) {
            if (record.stage == ManagedActivationStage.ACTIVATING || record.stage == ManagedActivationStage.VERIFIED) rollback(record, ACTIVATION_ROLLED_BACK)
            throw cancellation
        } catch (_: Exception) {
            if (record.stage == ManagedActivationStage.ACTIVATING || record.stage == ManagedActivationStage.VERIFIED) rollback(record, ACTIVATION_RECORD_OR_COMMAND_FAILED)
            else ActivationResult(false, null, ACTIVATION_RECORD_OR_COMMAND_FAILED)
        }
    }

    suspend fun rollbackActiveVersion(key: EnvironmentKey, componentId: String, reasonCode: String): ActivationResult {
        val record = store.read(key, componentId) ?: return ActivationResult(false, null, TRANSACTION_NOT_FOUND)
        val paths = validatePaths(key, componentId, record.versionDir)
            ?: return ActivationResult(false, null, INVALID_ACTIVATION_PATH)
        if (paths.currentLink != record.currentLink || !validPreviousTarget(record.currentLink, record.previousTarget)) {
            return ActivationResult(false, null, INVALID_ACTIVATION_PATH)
        }
        if (record.stage == ManagedActivationStage.ROLLED_BACK) {
            return ActivationResult(false, record.previousTarget?.let(::version), reasonCode)
        }
        return rollback(record, reasonCode)
    }

    private fun validPreviousTarget(currentLink: String, previousTarget: String?): Boolean {
        if (previousTarget == null || previousTarget == LEGACY_DIRECTORY) return true
        val parent = java.nio.file.Paths.get(currentLink).parent.normalize()
        val previous = runCatching { java.nio.file.Paths.get(previousTarget) }.getOrNull() ?: return false
        return previous.isAbsolute && previous.normalize() == previous && previous.startsWith(parent) &&
            previous.fileName.toString() !in RESERVED_VERSION_NAMES
    }

    private suspend fun rollback(record: ManagedActivationRecord, reasonCode: String): ActivationResult {
        val restored = withContext(NonCancellable) {
            runCatching { restoreCurrent(record.key, record.componentId, record.currentLink, record.previousTarget) }
                .getOrElse { Result.failure(it) }
        }
        if (restored.isSuccess) runCatching { store.write(record.copy(stage = ManagedActivationStage.ROLLED_BACK)) }
        return ActivationResult(false, record.previousTarget?.let(::version), if (restored.isSuccess) reasonCode else RECOVERY_FAILED)
    }

    private fun validatePaths(key: EnvironmentKey, componentId: String, versionDir: String): ActivationPaths? {
        if (!componentId.matches(COMPONENT_ID_PATTERN)) return null
        val rootfs = java.nio.file.Paths.get(key.rootfsPath).normalize()
        val version = java.nio.file.Paths.get(versionDir).normalize()
        if (!version.isAbsolute || version.toString() != versionDir || version.nameCount < 4) return null
        if (version.fileName.toString().isBlank() || version.fileName.toString() in RESERVED_VERSION_NAMES || version.fileName.toString().endsWith(".installing")) return null
        if (version.parent.fileName.toString() != componentId) return null
        if (version.parent.parent.toString() != "/opt/xiaole") return null
        if (rootfs.toString().isBlank()) return null
        val current = version.parent.resolve("current")
        return ActivationPaths(version.toString(), current.toString())
    }

    private fun version(path: String): String = java.nio.file.Paths.get(path).fileName.toString()

    private data class ActivationPaths(val versionDir: String, val currentLink: String)

    companion object {
        fun forContext(context: Context): ManagedComponentActivation {
            val app = context.applicationContext
            val store = ManagedActivationRecordStore(File(app.filesDir, "environment-state/activation"))
            suspend fun run(key: EnvironmentKey, command: String): Result<String> = runCatching {
                val identity = if (key.backend == LinuxExecutionBackend.PROOT) "user" else "root"
                val result = InstallerShellRunner.run(
                    command = command,
                    timeoutSeconds = 30,
                    environment = key.distribution.terminalEnvironment,
                    linuxRootfsPath = key.rootfsPath,
                    identity = identity,
                )
                if (result.exitCode != 0) error("managed activation command failed (${result.exitCode})")
                result.output.trim()
            }
            return ManagedComponentActivation(
                store = store,
                inspectCurrent = { key, component, current ->
                    run(key, inspectionCommand(component, current)).getOrThrow().ifBlank { null }
                },
                activateCurrent = { key, component, current, versionDir ->
                    run(key, activationCommand(component, current, versionDir)).map { }
                },
                restoreCurrent = { key, component, current, previous ->
                    run(key, restorationCommand(component, current, previous)).map { }
                },
            )
        }

        private fun inspectionCommand(component: String, current: String): String {
                    val quoted = shellQuote(current)
                    val legacy = when (component) {
                        "node" -> """
                            if "${'$'}xiaole_busybox" [ -L /usr/local/bin/node ]; then
                              xiaole_node_target=${'$'}("${'$'}xiaole_busybox" readlink -f /usr/local/bin/node)
                              case "${'$'}xiaole_node_target" in /opt/xiaole/node/*/bin/node) printf '%s\n' "${'$'}{xiaole_node_target%/bin/node}";; esac
                            fi
                        """.trimIndent()
                        "uv" -> """
                            if "${'$'}xiaole_busybox" [ -f /usr/local/bin/uv ]; then
                              xiaole_uv_target=${'$'}("${'$'}xiaole_busybox" sed -n 's#^exec \(/opt/xiaole/uv/[^ ]*\)/uv .*#\1#p' /usr/local/bin/uv)
                              printf '%s\n' "${'$'}xiaole_uv_target"
                            fi
                        """.trimIndent()
                         else -> ":"
                    }
                    return """
                        $GUEST_UTILITIES
                        if "${'$'}xiaole_busybox" [ -L $quoted ]; then "${'$'}xiaole_busybox" readlink -f $quoted
                        elif "${'$'}xiaole_busybox" [ -d $quoted ]; then printf '%s\n' ${shellQuote(LEGACY_DIRECTORY)}
                        else
                          $legacy
                        fi
                    """.trimIndent()
        }

        private const val LEGACY_DIRECTORY = "__XIAOLE_LEGACY_DIRECTORY__"

        private fun activationCommand(componentId: String, current: String, versionDir: String): String {
            val currentQuoted = shellQuote(current)
            val versionQuoted = shellQuote(versionDir)
            val temporaryQuoted = shellQuote("$current.next")
            val legacyQuoted = shellQuote("$current.legacy")
            val bindingPreflight = bindingPreflight(componentId)
            val bindings = bindingCommands(componentId)
            return """
                $GUEST_UTILITIES
                $bindingPreflight
                "${'$'}xiaole_busybox" test -d $versionQuoted || exit 70
                "${'$'}xiaole_busybox" rm -f $temporaryQuoted
                "${'$'}xiaole_busybox" ln -s $versionQuoted $temporaryQuoted || exit 71
                if "${'$'}xiaole_busybox" [ -d $currentQuoted ] && ! "${'$'}xiaole_busybox" [ -L $currentQuoted ]; then
                  "${'$'}xiaole_busybox" [ ! -e $legacyQuoted ] || exit 72
                  "${'$'}xiaole_busybox" mv $currentQuoted $legacyQuoted || exit 72
                fi
                "${'$'}xiaole_busybox" mv -fT $temporaryQuoted $currentQuoted || {
                  if "${'$'}xiaole_busybox" [ -d $legacyQuoted ] && ! "${'$'}xiaole_busybox" [ -e $currentQuoted ]; then "${'$'}xiaole_busybox" mv $legacyQuoted $currentQuoted; fi
                  exit 73
                }
                $bindings
            """.trimIndent()
        }

        private fun restorationCommand(componentId: String, current: String, previous: String?): String {
            val currentQuoted = shellQuote(current)
            val temporaryQuoted = shellQuote("$current.restore")
            val legacyQuoted = shellQuote("$current.legacy")
            val restore = when {
                previous == LEGACY_DIRECTORY -> """
                    if "${'$'}xiaole_busybox" [ -L $currentQuoted ]; then "${'$'}xiaole_busybox" rm -f $currentQuoted || exit 74; fi
                    if "${'$'}xiaole_busybox" [ -d $legacyQuoted ] && ! "${'$'}xiaole_busybox" [ -e $currentQuoted ]; then "${'$'}xiaole_busybox" mv $legacyQuoted $currentQuoted || exit 74; fi
                """.trimIndent()
                previous != null && previous.startsWith(java.nio.file.Paths.get(current).parent.toString() + "/") -> """
                    "${'$'}xiaole_busybox" rm -f $temporaryQuoted
                    "${'$'}xiaole_busybox" ln -s ${shellQuote(previous)} $temporaryQuoted || exit 75
                    "${'$'}xiaole_busybox" mv -fT $temporaryQuoted $currentQuoted || exit 76
                """.trimIndent()
                previous == null -> """
                    if "${'$'}xiaole_busybox" [ -L $currentQuoted ]; then "${'$'}xiaole_busybox" rm -f $currentQuoted || exit 77; fi
                    if "${'$'}xiaole_busybox" [ -d $legacyQuoted ] && ! "${'$'}xiaole_busybox" [ -e $currentQuoted ]; then "${'$'}xiaole_busybox" mv $legacyQuoted $currentQuoted || exit 77; fi
                """.trimIndent()
                else -> "exit 78"
            }
            return """
                $GUEST_UTILITIES
                ${bindingPreflight(componentId)}
                $restore
                ${bindingCommands(componentId)}
            """.trimIndent()
        }

        private fun bindingPreflight(componentId: String): String {
            val names = when (componentId) {
                "node" -> listOf("node", "npm", "npx")
                "uv" -> listOf("uv", "uvx")
                "apk-analysis" -> listOf("java", "jadx", "apktool", "smali", "baksmali")
                else -> emptyList()
            }
            return names.joinToString(" && ") { name ->
                val path = shellQuote("/usr/local/bin/$name")
                val allowed = when (componentId) {
                    "node" -> "/opt/xiaole/node/*/bin/$name|/opt/xiaole/node/*/lib/node_modules/npm/bin/*|../../../opt/xiaole/node/current/bin/$name"
                    "apk-analysis" -> "/opt/xiaole/apk-analysis/*|../../../opt/xiaole/apk-analysis/current/*"
                    else -> return@joinToString """
                        if [ -e $path ] || [ -L $path ]; then
                          [ ! -L $path ] && [ -f $path ] || exit 79
                          "${'$'}xiaole_busybox" grep -qx 'exec /opt/xiaole/uv/[^ /]*/$name "${'$'}@"' $path || exit 79
                        fi
                    """.trimIndent()
                }
                """
                    if [ -e $path ] || [ -L $path ]; then
                      xiaole_existing=${'$'}("${'$'}xiaole_busybox" readlink -f $path 2>/dev/null || "${'$'}xiaole_busybox" readlink $path 2>/dev/null || true)
                      case "${'$'}xiaole_existing" in $allowed) ;; *) exit 79;; esac
                    fi
                """.trimIndent()
            }.ifBlank { "true" }
        }

        private fun bindingCommands(componentId: String): String {
            val bin = "/usr/local/bin"
            return when (componentId) {
                "node" -> listOf("node", "npm", "npx").joinToString(" && ") { name ->
                    val path = shellQuote("$bin/$name")
                    val target = shellQuote("../../../opt/xiaole/node/current/bin/$name")
                    """
                        if [ -e $path ] || [ -L $path ]; then
                          xiaole_existing=${'$'}("${'$'}xiaole_busybox" readlink -f $path 2>/dev/null || "${'$'}xiaole_busybox" readlink $path 2>/dev/null || true)
                          case "${'$'}xiaole_existing" in /opt/xiaole/node/*/bin/$name|/opt/xiaole/node/*/lib/node_modules/npm/bin/*|../../../opt/xiaole/node/current/bin/$name) ;; *) exit 79;; esac
                        fi
                        "${'$'}xiaole_busybox" ln -sfn $target $path
                    """.trimIndent()
                }
                "apk-analysis" -> buildList {
                    add("jadx" to "jadx/bin/jadx")
                    add("java" to "bin/java")
                    add("apktool" to "bin/apktool")
                    add("smali" to "bin/smali")
                    add("baksmali" to "bin/baksmali")
                }.joinToString(" && ") { (name, relative) ->
                    val path = shellQuote("$bin/$name")
                    val target = shellQuote("../../../opt/xiaole/apk-analysis/current/$relative")
                    """
                        if [ -e $path ] || [ -L $path ]; then
                          xiaole_existing=${'$'}("${'$'}xiaole_busybox" readlink -f $path 2>/dev/null || "${'$'}xiaole_busybox" readlink $path 2>/dev/null || true)
                          case "${'$'}xiaole_existing" in /opt/xiaole/apk-analysis/*|../../../opt/xiaole/apk-analysis/current/*) ;; *) exit 79;; esac
                        fi
                        "${'$'}xiaole_busybox" ln -sfn $target $path
                    """.trimIndent()
                }
                "uv" -> listOf("uv", "uvx").joinToString(" && ") { name ->
                    val path = shellQuote("$bin/$name")
                    val wrapper = "#!/bin/sh\nexport UV_PYTHON_INSTALL_DIR=/opt/xiaole/python\nexport UV_PYTHON_BIN_DIR=/usr/local/bin\nexport UV_PYTHON_INSTALL_BIN=1\nexport UV_TOOL_DIR=/opt/xiaole/uv-tools\nexport UV_TOOL_BIN_DIR=/usr/local/bin\nexec /opt/xiaole/uv/current/$name \"${'$'}@\"\n"
                    val temporary = shellQuote("$bin/.$name.activation")
                    "printf %s ${shellQuote(wrapper)} > $temporary && ${'$'}xiaole_busybox chmod 0755 $temporary && ${'$'}xiaole_busybox mv -f $temporary $path"
                }
                else -> "true"
            }
        }

        const val INVALID_ACTIVATION_PATH = "INVALID_ACTIVATION_PATH"
        const val VERIFICATION_FAILED = "VERIFICATION_FAILED"
        const val SWITCH_FAILED = "ACTIVATION_SWITCH_FAILED"
        const val ACTIVE_VERIFICATION_FAILED = "ACTIVE_VERSION_VERIFICATION_FAILED"
        const val ACTIVATION_RECORD_OR_COMMAND_FAILED = "ACTIVATION_RECORD_OR_COMMAND_FAILED"
        const val ACTIVATION_ROLLED_BACK = "ACTIVATION_ROLLED_BACK"
        const val STAGED_NOT_VERIFIED = "STAGED_NOT_VERIFIED"
        const val RECOVERY_FAILED = "ACTIVATION_RECOVERY_FAILED"
        const val TRANSACTION_NOT_FOUND = "ACTIVATION_TRANSACTION_NOT_FOUND"
        const val UNSUPPORTED_CURRENT_TARGET = "UNSUPPORTED_CURRENT_TARGET"
        private val COMPONENT_ID_PATTERN = Regex("[a-z][a-z0-9_-]{0,63}")
        private val RESERVED_VERSION_NAMES = setOf("current", "current.next", "current.restore")
        private val GUEST_UTILITIES = "xiaole_guest_tool() { command \"${'$'}@\"; }; xiaole_busybox=xiaole_guest_tool"
    }
}
