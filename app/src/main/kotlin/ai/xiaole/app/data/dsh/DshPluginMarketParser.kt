package ai.xiaole.app.data.dsh

import org.json.JSONArray
import org.json.JSONObject

internal object DshPluginMarketParser {
    fun parseCatalog(raw: String): List<DshPluginMarketPlugin> {
        val array = JSONArray(raw)
        return buildList(array.length()) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                parsePlugin(item)?.let(::add)
            }
        }
    }

    fun parseStats(raw: String): DshPluginMarketStats {
        val json = JSONObject(raw)
        return DshPluginMarketStats(
            total = json.optInt("total", 0).coerceAtLeast(0),
            verified = json.optInt("verified", 0).coerceAtLeast(0),
        )
    }

    private fun parsePlugin(item: JSONObject): DshPluginMarketPlugin? {
        val slug = item.optString("s").trim()
        val owner = item.optString("o").trim()
        val displayName = item.optString("n").trim().ifBlank { slug }
        if (slug.isBlank() || owner.isBlank() || displayName.isBlank()) return null
        val repository = item.optJSONObject("r")
        return DshPluginMarketPlugin(
            slug = slug,
            owner = owner,
            displayName = displayName,
            version = item.optString("vr").trim().takeIf(String::isNotBlank),
            category = item.optString("c").trim(),
            tags = item.optJSONArray("t").toStrings(),
            features = item.optJSONArray("f").toStrings(),
            description = item.optString("d").trim(),
            repository = repository?.optString("repo")?.trim()?.takeIf(String::isNotBlank),
            npmPackage = repository?.optString("npmPackage")?.trim()?.takeIf(String::isNotBlank),
            verification = item.optString("v").trim().takeIf(String::isNotBlank),
            updatedAt = item.optString("u").trim().takeIf(String::isNotBlank),
            addedAt = item.optString("a").trim().takeIf(String::isNotBlank),
            stars = item.optLong("sg", 0).coerceAtLeast(0),
            forks = item.optLong("fk", 0).coerceAtLeast(0),
            manualInstall = item.optBoolean("mi", false),
        )
    }
}

private fun JSONArray?.toStrings(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            optString(index).trim().takeIf(String::isNotBlank)?.let(::add)
        }
    }
}
