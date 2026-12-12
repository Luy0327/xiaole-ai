package ai.xiaole.app.data.dsh

import android.content.Context
import ai.xiaole.app.agent.model.provider.AgentHttpClient
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

internal class DshPluginMarketRepository(
    context: Context,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val client = AgentHttpClient.client

    suspend fun load(
        language: DshPluginMarketLanguage = DshPluginMarketLanguage.ZH,
        forceRefresh: Boolean = false,
    ): Result<DshPluginMarketSnapshot> = withContext(Dispatchers.IO) {
        val cached = readCache(language)
        if (!forceRefresh && cached != null && now() - cached.fetchedAt < CACHE_TTL_MS) {
            return@withContext Result.success(cached)
        }
        runCatching { fetch(language) }.recoverCatching { failure ->
            cached ?: throw failure
        }
    }

    private fun fetch(language: DshPluginMarketLanguage): DshPluginMarketSnapshot {
        val catalog = getJson(CATALOG_URL.format(language.wireName))
        val stats = getJson(STATS_URL)
        val snapshot = DshPluginMarketSnapshot(
            plugins = DshPluginMarketParser.parseCatalog(catalog),
            stats = DshPluginMarketParser.parseStats(stats),
            language = language,
            fetchedAt = now(),
            source = DshPluginMarketSource.NETWORK,
        )
        writeCache(language, catalog, stats, snapshot.fetchedAt)
        return snapshot
    }

    private fun getJson(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("DSH market request failed: HTTP ${response.code}")
            val body = response.body
            if (body.contentLength() > MAX_RESPONSE_BYTES) throw IOException("DSH market response is too large")
            return body.string().also { text ->
                if (text.toByteArray(StandardCharsets.UTF_8).size > MAX_RESPONSE_BYTES) {
                    throw IOException("DSH market response is too large")
                }
            }
        }
    }

    private fun readCache(language: DshPluginMarketLanguage): DshPluginMarketSnapshot? {
        val directory = cacheDirectory()
        val catalogFile = File(directory, "plugins.${language.wireName}.json")
        val statsFile = File(directory, "stats.json")
        val metadataFile = File(directory, "metadata.${language.wireName}.json")
        if (!catalogFile.isFile || !statsFile.isFile || !metadataFile.isFile) return null
        return runCatching {
            val metadata = JSONObject(metadataFile.readText(StandardCharsets.UTF_8))
            DshPluginMarketSnapshot(
                plugins = DshPluginMarketParser.parseCatalog(catalogFile.readText(StandardCharsets.UTF_8)),
                stats = DshPluginMarketParser.parseStats(statsFile.readText(StandardCharsets.UTF_8)),
                language = language,
                fetchedAt = metadata.optLong("fetched_at", 0L),
                source = DshPluginMarketSource.CACHE,
            )
        }.getOrNull()?.takeIf { it.fetchedAt > 0L }
    }

    private fun writeCache(language: DshPluginMarketLanguage, catalog: String, stats: String, fetchedAt: Long) {
        val directory = cacheDirectory()
        writeAtomically(File(directory, "plugins.${language.wireName}.json"), catalog)
        writeAtomically(File(directory, "stats.json"), stats)
        writeAtomically(
            File(directory, "metadata.${language.wireName}.json"),
            JSONObject().put("fetched_at", fetchedAt).toString(),
        )
    }

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, ".${target.name}.tmp")
        temporary.writeText(text, StandardCharsets.UTF_8)
        if (!temporary.renameTo(target)) {
            temporary.delete()
            throw IOException("Unable to save DSH market cache")
        }
    }

    private fun cacheDirectory(): File = File(appContext.filesDir, CACHE_DIRECTORY)

    private companion object {
        const val CACHE_DIRECTORY = "dsh-market"
        const val CACHE_TTL_MS = 60L * 60L * 1000L
        const val MAX_RESPONSE_BYTES = 16L * 1024L * 1024L
        const val CATALOG_URL = "https://api.dsh-plugin.org/plugins.%s.json"
        const val STATS_URL = "https://api.dsh-plugin.org/stats.json"
        const val USER_AGENT = "Xiaole-DSH-Market"
    }
}
