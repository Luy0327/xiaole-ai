package io.github.luy.xiaoleai.data.library

import java.io.File

internal class CommunityArtifactCache(
    private val directory: File,
) {
    fun write(
        item: CommunityItemManifest,
        artifact: CommunityArtifact,
        payload: ByteArray,
        maxBytes: Long = CommunityCatalogRemote.DEFAULT_MAX_ARTIFACT_BYTES,
    ): File {
        val failure = CommunityArtifactVerifier.payloadFailure(artifact, payload, maxBytes)
        if (failure != null) {
            throw CommunityArtifactException(failure, "社区产物缓存前校验失败：$failure")
        }
        val targetDirectory = File(directory, safePathPart(item.id)).apply { mkdirs() }
        val target = File(targetDirectory, fileName(item, artifact))
        val temporary = File(targetDirectory, "${target.name}.part")
        runCatching {
            temporary.writeBytes(payload)
            val moved = temporary.renameTo(target) ||
                ((!target.exists() || target.delete()) && temporary.renameTo(target))
            check(moved)
        }.getOrElse { error ->
            temporary.delete()
            throw error
        }
        return target
    }

    fun read(
        item: CommunityItemManifest,
        artifact: CommunityArtifact,
        maxBytes: Long = CommunityCatalogRemote.DEFAULT_MAX_ARTIFACT_BYTES,
    ): ByteArray? {
        val target = File(File(directory, safePathPart(item.id)), fileName(item, artifact))
        if (!target.isFile) return null
        val payload = runCatching { target.readBytes() }.getOrNull() ?: run {
            target.delete()
            return null
        }
        if (CommunityArtifactVerifier.payloadFailure(artifact, payload, maxBytes) != null) {
            target.delete()
            return null
        }
        return payload
    }

    private fun fileName(item: CommunityItemManifest, artifact: CommunityArtifact): String =
        "${safePathPart(item.id)}-${safePathPart(item.version)}-${artifact.sha256}.bin"

    private fun safePathPart(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]"), "_")
}
