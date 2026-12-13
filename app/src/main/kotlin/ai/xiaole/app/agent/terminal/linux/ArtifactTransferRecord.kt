package ai.xiaole.app.agent.terminal.linux

import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONObject

internal enum class ArtifactValidatorType {
    ETAG,
    LAST_MODIFIED,
}

internal data class ArtifactValidator(
    val type: ArtifactValidatorType,
    val value: String,
)

internal data class ArtifactTransferRecord(
    val artifactId: String,
    val version: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val validator: ArtifactValidator?,
)

internal object ArtifactTransferRecordStore {
    private const val SCHEMA_VERSION = 1
    private const val SUFFIX = ".transfer.json"

    fun read(partialFile: File): ArtifactTransferRecord? {
        val metadata = metadataFile(partialFile)
        if (!metadata.isFile) return null
        return runCatching {
            val json = JSONObject(metadata.readText())
            require(json.getInt("schemaVersion") == SCHEMA_VERSION)
            val validatorJson = json.optJSONObject("validator")
            val validator = validatorJson?.let {
                ArtifactValidator(
                    type = ArtifactValidatorType.valueOf(it.getString("type")),
                    value = it.getString("value"),
                )
            }
            ArtifactTransferRecord(
                artifactId = json.getString("artifactId"),
                version = json.getString("version"),
                url = json.getString("url"),
                sizeBytes = json.getLong("sizeBytes"),
                sha256 = json.getString("sha256"),
                validator = validator,
            ).also(::validate)
        }.getOrNull()
    }

    fun write(partialFile: File, record: ArtifactTransferRecord) {
        validate(record)
        val parent = partialFile.parentFile ?: error("partial artifact parent is missing")
        if (!parent.exists() && !parent.mkdirs()) error("partial artifact directory unavailable")
        val validator = record.validator?.let {
            JSONObject().put("type", it.type.name).put("value", it.value)
        } ?: JSONObject.NULL
        val json = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("artifactId", record.artifactId)
            .put("version", record.version)
            .put("url", record.url)
            .put("sizeBytes", record.sizeBytes)
            .put("sha256", record.sha256)
            .put("validator", validator)
        val temporary = File(parent, ".${partialFile.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(json.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            java.nio.file.Files.move(
                temporary.toPath(),
                metadataFile(partialFile).toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun delete(partialFile: File) {
        partialFile.delete()
        metadataFile(partialFile).delete()
    }

    private fun validate(record: ArtifactTransferRecord) {
        require(record.artifactId.isNotBlank() && record.artifactId.length <= 160)
        require(record.version.isNotBlank() && record.version.length <= 160)
        require(record.url.isNotBlank() && record.url.length <= 2_048)
        require(record.sizeBytes > 0)
        require(record.sha256.matches(Regex("[0-9a-fA-F]{64}")))
        require(record.validator == null || record.validator.value.isNotBlank() && record.validator.value.length <= 512)
    }

    fun metadataFile(partialFile: File): File = File(partialFile.parentFile, partialFile.name + SUFFIX)
}
