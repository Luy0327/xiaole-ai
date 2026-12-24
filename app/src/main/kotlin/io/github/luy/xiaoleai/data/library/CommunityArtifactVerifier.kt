package io.github.luy.xiaoleai.data.library

import java.io.IOException
import java.net.URI

internal enum class CommunityArtifactFailure {
    InvalidUrl,
    TooLarge,
    SizeMismatch,
    HashMismatch,
}

internal class CommunityArtifactException(
    val code: CommunityArtifactFailure,
    message: String,
) : IOException(message)

internal object CommunityArtifactVerifier {
    fun metadataFailure(artifact: CommunityArtifact, maxBytes: Long): CommunityArtifactFailure? {
        if (maxBytes <= 0L || artifact.size > maxBytes) return CommunityArtifactFailure.TooLarge
        if (!isHttpsUrl(artifact.url)) return CommunityArtifactFailure.InvalidUrl
        return null
    }

    fun payloadFailure(
        artifact: CommunityArtifact,
        payload: ByteArray,
        maxBytes: Long,
    ): CommunityArtifactFailure? {
        metadataFailure(artifact, maxBytes)?.let { return it }
        if (payload.size.toLong() > maxBytes) return CommunityArtifactFailure.TooLarge
        if (payload.size.toLong() != artifact.size) return CommunityArtifactFailure.SizeMismatch
        if (sha256Hex(payload) != artifact.sha256) return CommunityArtifactFailure.HashMismatch
        return null
    }

    private fun isHttpsUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
}
