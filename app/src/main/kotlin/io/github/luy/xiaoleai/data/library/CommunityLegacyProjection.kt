package io.github.luy.xiaoleai.data.library

/**
 * 统一索引尚未发布时，把旧的提示词库、Skill 库索引投影成统一条目。
 *
 * 旧库的 `author/slug` 作为稳定 id；同一个 id 在统一索引里出现时，统一索引优先。
 */
internal object CommunityLegacyProjection {
    fun legacyId(author: String, slug: String): String =
        "$author/$slug".lowercase()
            .replace(Regex("[^a-z0-9_-]"), "-")
            .trim('-')
            .ifBlank { "item" }

    fun migrationReport(
        items: List<CommunityItemManifest>,
        skipped: List<String>,
    ): String = buildString {
        appendLine("source=legacy")
        appendLine("migrated=${items.size}")
        items.forEach { appendLine("item=${it.kind}/${it.id}") }
        if (skipped.isNotEmpty()) {
            appendLine("skipped=${skipped.size}")
            skipped.forEach { appendLine("skip=$it") }
        }
    }

    fun fromLibrary(
        kind: CommunityItemKind,
        index: LibraryIndex,
    ): List<CommunityItemManifest> {
        val repository = index.repository.takeIf { it.isNotBlank() }
            ?: when (kind) {
                CommunityItemKind.SystemPrompt -> LibraryKind.Prompts.fullName
                CommunityItemKind.Skill -> LibraryKind.Skills.fullName
                else -> return emptyList()
            }
        val commit = index.commit.takeIf { it.matches(Regex("^[0-9a-fA-F]{7,64}$")) } ?: return emptyList()
        return index.items.map { item ->
            CommunityItemManifest(
                id = legacyId(item.author, item.slug),
                kind = kind.wireValue,
                title = item.name.ifBlank { item.slug },
                summary = item.description.ifBlank { item.name }.take(240),
                version = "1.0.0",
                author = CommunityAuthor(
                    name = item.author,
                    url = "https://github.com/${item.author}",
                ),
                license = "NOASSERTION",
                tags = item.tags,
                content = kotlinx.serialization.json.JsonObject(emptyMap()),
                artifacts = listOf(
                    CommunityArtifact(
                        url = "https://raw.githubusercontent.com/$repository/$commit/${item.path}",
                        size = item.size ?: item.chars?.toLong() ?: 1L,
                        sha256 = item.sha256 ?: "0".repeat(64),
                        mediaType = if (kind == CommunityItemKind.Skill) "application/zip" else "text/markdown",
                    ),
                ),
                source = CommunitySource(repository, commit),
                legacy = true,
            )
        }
    }
}
