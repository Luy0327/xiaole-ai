package io.github.luy.xiaoleai.data.library

/** “我的”页里的本地内容，来源与状态与社区条目分开记录。 */
internal enum class CommunityLocalSource {
    Local,
    Community,
}

internal data class CommunityLocalItem(
    val kind: CommunityItemKind,
    val id: String,
    val title: String,
    val summary: String,
    val version: String? = null,
    val source: CommunityLocalSource = CommunityLocalSource.Local,
    val communityId: String? = null,
    val status: String? = null,
)

/**
 * 按稳定 ID 把本地内容与社区条目关联起来。
 *
 * 社区条目 id 是社区目录里的稳定值；本地内容没有社区 id 时仍是本地条目。
 * 同一类型里按 communityId 去重，保留本地状态更具体的那一条。
 */
internal object CommunityLocalProjection {
    fun merge(
        kind: CommunityItemKind,
        local: List<CommunityLocalItem>,
        community: List<CommunityItemManifest>,
        includeCommunityOnly: Boolean = true,
    ): List<CommunityLocalItem> {
        val scoped = community.filter { it.itemKind == kind }
        val communityById = scoped.associateBy { it.id }
        val communityByPackage = scoped
            .mapNotNull { manifest -> manifest.packageName?.let { it to manifest } }
            .toMap()
        val merged = local.map { item ->
            val remote = item.communityId?.let { communityById[it] ?: communityByPackage[it] }
            if (remote == null) {
                item.copy(communityId = null)
            } else {
                item.copy(
                    communityId = remote.id,
                    title = item.title.ifBlank { remote.title },
                    summary = item.summary.ifBlank { remote.summary },
                    version = item.version ?: remote.version,
                    source = CommunityLocalSource.Community,
                )
            }
        }.toMutableList()
        val linkedIds = merged.mapNotNull { it.communityId }.toSet()
        if (includeCommunityOnly) communityById.values
            .filterNot { it.id in linkedIds }
            .sortedBy { it.title.lowercase() }
            .forEach { remote ->
                merged += CommunityLocalItem(
                    kind = kind,
                    id = remote.id,
                    title = remote.title,
                    summary = remote.summary,
                    version = remote.version,
                    source = CommunityLocalSource.Community,
                    communityId = remote.id,
                )
            }
        return merged
            .distinctBy { it.communityId ?: "local:${it.id}" }
            .sortedWith(compareByDescending<CommunityLocalItem> { it.source == CommunityLocalSource.Local }.thenBy { it.title.lowercase() })
    }
}
