package ai.xiaole.app.data.dsh

internal data class DshPluginMarketPlugin(
    val slug: String,
    val owner: String,
    val displayName: String,
    val version: String?,
    val category: String,
    val tags: List<String>,
    val features: List<String>,
    val description: String,
    val repository: String?,
    val npmPackage: String?,
    val verification: String?,
    val updatedAt: String?,
    val addedAt: String?,
    val stars: Long,
    val forks: Long,
    val manualInstall: Boolean,
) {
    val webInstallable: Boolean
        get() = !manualInstall && !npmPackage.isNullOrBlank()

    val searchText: String
        get() = buildString {
            append(displayName).append('\n')
            append(slug).append('\n')
            append(owner).append('\n')
            append(category).append('\n')
            append(tags.joinToString(" ")).append('\n')
            append(features.joinToString(" ")).append('\n')
            append(description)
        }.lowercase()
}

internal data class DshPluginMarketStats(
    val total: Int,
    val verified: Int,
)

internal enum class DshPluginMarketSource {
    NETWORK,
    CACHE,
}

internal data class DshPluginMarketSnapshot(
    val plugins: List<DshPluginMarketPlugin>,
    val stats: DshPluginMarketStats,
    val language: DshPluginMarketLanguage,
    val fetchedAt: Long,
    val source: DshPluginMarketSource,
) {
    val categories: List<String>
        get() = plugins.map { it.category }.filter(String::isNotBlank).distinct().sorted()

    fun filter(query: String = "", category: String? = null): List<DshPluginMarketPlugin> {
        val normalizedQuery = query.trim().lowercase()
        return plugins.filter { plugin ->
            (normalizedQuery.isBlank() || plugin.searchText.contains(normalizedQuery)) &&
                (category.isNullOrBlank() || plugin.category == category)
        }
    }
}

internal enum class DshPluginMarketLanguage(val wireName: String) {
    ZH("zh"),
    EN("en"),
}
