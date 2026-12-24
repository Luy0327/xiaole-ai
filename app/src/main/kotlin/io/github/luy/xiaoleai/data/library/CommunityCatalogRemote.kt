package io.github.luy.xiaoleai.data.library

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal data class CommunityRepositoryRef(
    val owner: String,
    val name: String,
) {
    init {
        require(owner.isNotBlank() && name.isNotBlank()) { "社区仓库不能为空" }
        require(owner.none { it.isWhitespace() || it == '/' }) { "社区仓库 owner 不合规" }
        require(name.none { it.isWhitespace() || it == '/' }) { "社区仓库名称不合规" }
    }

    val fullName: String get() = "$owner/$name"

    companion object {
        fun fromFullName(value: String): CommunityRepositoryRef? {
            val parts = value.trim().split('/')
            if (parts.size != 2) return null
            return runCatching { CommunityRepositoryRef(parts[0], parts[1]) }.getOrNull()
        }
    }
}

internal class CommunityCatalogRemote(
    private val http: GitHubHttp,
    private val repository: CommunityRepositoryRef,
) {
    suspend fun fetchIndex(token: String?, ref: String = DEFAULT_REF): CommunityCatalogIndex {
        require(ref.isNotBlank()) { "索引提交或分支不能为空" }
        val path = contentsPath("catalog/index.json", ref)
        val bytes = http.apiRaw(path, token, MAX_INDEX_BYTES)
        return CommunityCatalogManifestParser.parseIndex(bytes.toString(Charsets.UTF_8))
    }

    /** 统一索引发布前读取旧提示词库或 Skill 库的 index.json。 */
    suspend fun fetchLegacyIndex(kind: LibraryKind, token: String?, ref: String = DEFAULT_REF): LibraryIndex {
        require(ref.isNotBlank()) { "索引提交或分支不能为空" }
        val path = contentsPath("index.json", ref)
        val bytes = http.apiRaw(path, token, MAX_INDEX_BYTES)
        return runCatching { LibraryJson.decodeFromString<LibraryIndex>(bytes.toString(Charsets.UTF_8)) }
            .getOrElse { error -> throw GitHubException(0, error.message ?: "旧库索引无法解析") }
            .also { index ->
                require(index.schema == 1 && index.kind == kind.itemsDir && index.commit.isNotBlank()) {
                    "旧库索引与 $kind 不匹配"
                }
            }
    }

    private fun contentsPath(file: String, ref: String): String = buildString {
        append("/repos/")
        append(repository.fullName)
        append("/contents/")
        append(file)
        append("?ref=")
        append(URLEncoder.encode(ref, StandardCharsets.UTF_8.name()))
    }

    suspend fun fetchArtifact(
        artifact: CommunityArtifact,
        token: String?,
        maxBytes: Long = DEFAULT_MAX_ARTIFACT_BYTES,
    ): ByteArray {
        CommunityArtifactVerifier.metadataFailure(artifact, maxBytes)?.let { failure ->
            throw CommunityArtifactException(failure, "社区产物下载前校验失败：$failure")
        }
        val bytes = http.publicFile(artifact.url, token, maxBytes)
        CommunityArtifactVerifier.payloadFailure(artifact, bytes, maxBytes)?.let { failure ->
            throw CommunityArtifactException(failure, "社区产物校验失败：$failure")
        }
        return bytes
    }

    companion object {
        const val DEFAULT_REF = "main"
        const val DEFAULT_MAX_ARTIFACT_BYTES = 64L * 1024 * 1024
        private const val MAX_INDEX_BYTES = 4L * 1024 * 1024
    }
}
