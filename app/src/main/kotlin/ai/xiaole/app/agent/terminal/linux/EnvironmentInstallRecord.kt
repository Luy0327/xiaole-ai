package ai.xiaole.app.agent.terminal.linux

import ai.xiaole.app.agent.terminal.LinuxDistribution
import ai.xiaole.app.agent.terminal.LinuxExecutionBackend
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal enum class EnvironmentInstallOperation {
    INSTALL,
    REPAIR,
    UPDATE,
}

internal enum class EnvironmentInstallState {
    QUEUED,
    CHECKING,
    DOWNLOADING,
    EXTRACTING,
    CONFIGURING,
    VERIFYING,
    ACTIVATING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    INTERRUPTED;

    val isTerminal: Boolean
        get() = this == SUCCEEDED || this == FAILED || this == CANCELLED || this == INTERRUPTED

    companion object {
        val activeStates = setOf(QUEUED, CHECKING, DOWNLOADING, EXTRACTING, CONFIGURING, VERIFYING, ACTIVATING)
    }
}

internal data class EnvironmentInstallRequest(
    val key: EnvironmentKey,
    val componentId: String,
    val operation: EnvironmentInstallOperation,
)

internal data class EnvironmentInstallTask(
    val id: String,
    val request: EnvironmentInstallRequest,
    val label: String,
    val state: EnvironmentInstallState,
    val progressBytes: Long,
    val totalBytes: Long?,
    val reasonCode: String?,
    val summary: String?,
    val startedAt: Long,
    val updatedAt: Long,
)

internal data class EnvironmentInstallCompletion(
    val success: Boolean,
    val summary: String,
    val reasonCode: String? = null,
)

internal fun interface EnvironmentInstallProgressReporter {
    suspend fun update(state: EnvironmentInstallState, progressBytes: Long, totalBytes: Long?)
}

internal class EnvironmentInstallRecordStore(private val file: File) {
    @Synchronized
    fun read(): List<EnvironmentInstallTask> {
        if (!file.isFile) return emptyList()
        return runCatching {
            val array = JSONObject(file.readText()).getJSONArray("tasks")
            buildList {
                for (index in 0 until array.length()) add(readTask(array.getJSONObject(index)))
            }.also { tasks -> require(tasks.map { it.id }.distinct().size == tasks.size) }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun write(tasks: List<EnvironmentInstallTask>) {
        require(tasks.map { it.id }.distinct().size == tasks.size)
        val parent = file.parentFile ?: error("install task directory is missing")
        if (!parent.exists() && !parent.mkdirs()) error("install task directory unavailable")
        val document = JSONObject().put(
            "schemaVersion",
            SCHEMA_VERSION,
        ).put("tasks", JSONArray().also { array -> tasks.forEach { array.put(taskJson(it)) } })
        val temporary = File(parent, ".${file.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(document.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            java.nio.file.Files.move(
                temporary.toPath(),
                file.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun taskJson(task: EnvironmentInstallTask): JSONObject = JSONObject()
        .put("id", task.id)
        .put("label", task.label)
        .put("state", task.state.name)
        .put("progressBytes", task.progressBytes)
        .put("totalBytes", task.totalBytes ?: JSONObject.NULL)
        .put("reasonCode", task.reasonCode ?: JSONObject.NULL)
        .put("summary", task.summary ?: JSONObject.NULL)
        .put("startedAt", task.startedAt)
        .put("updatedAt", task.updatedAt)
        .put("request", JSONObject()
            .put("distribution", task.request.key.distribution.wireName)
            .put("backend", task.request.key.backend.wireName)
            .put("rootfsPath", task.request.key.rootfsPath)
            .put("installationId", task.request.key.installationId)
            .put("componentId", task.request.componentId)
            .put("operation", task.request.operation.name))

    private fun readTask(json: JSONObject): EnvironmentInstallTask {
        val request = json.getJSONObject("request")
        return EnvironmentInstallTask(
            id = json.getString("id"),
            request = EnvironmentInstallRequest(
                key = EnvironmentKey(
                    distribution = enumWireValue(request.getString("distribution"), LinuxDistribution.entries.toList()) { it.wireName },
                    backend = enumWireValue(request.getString("backend"), LinuxExecutionBackend.entries.toList()) { it.wireName },
                    rootfsPath = request.getString("rootfsPath"),
                    installationId = request.getString("installationId"),
                ),
                componentId = request.getString("componentId"),
                operation = enumValue(request.getString("operation")),
            ),
            label = json.getString("label"),
            state = enumValue(json.getString("state")),
            progressBytes = json.getLong("progressBytes"),
            totalBytes = json.optNullableLong("totalBytes"),
            reasonCode = json.optNullableString("reasonCode"),
            summary = json.optNullableString("summary"),
            startedAt = json.getLong("startedAt"),
            updatedAt = json.getLong("updatedAt"),
        )
    }

    private fun <T> enumWireValue(value: String, values: List<T>, wireName: (T) -> String): T =
        values.firstOrNull { wireName(it) == value } ?: error("unknown wire value")

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        enumValues<T>().firstOrNull { it.name == value } ?: error("unknown enum value")

    companion object {
        private const val SCHEMA_VERSION = 1
    }
}

private fun JSONObject.optNullableString(name: String): String? =
    if (!has(name) || isNull(name)) null else getString(name)

private fun JSONObject.optNullableLong(name: String): Long? =
    if (!has(name) || isNull(name)) null else getLong(name)
