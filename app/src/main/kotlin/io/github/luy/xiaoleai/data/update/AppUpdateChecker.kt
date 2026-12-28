package io.github.luy.xiaoleai.data.update

import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.terminal.linux.GithubReleaseMirrors
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.core.MapleBrand
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * 发布清单里的最新版本。[version] 已去掉 v 前缀；[notes] 为空表示清单没有附更新说明。
 * [size]（字节）与 [sha256]（小写十六进制）可选；给出时下载完成后逐项校验，不一致即判定失败。
 * [mandatory] 来自发布清单的强制更新开关：为 true 时更新弹窗没有“下次再说”，返回键与点空白处都关不掉。
 */
internal data class AppLatestRelease(
    val version: String,
    val url: String,
    val notes: String = "",
    val size: Long? = null,
    val sha256: String? = null,
    val comparisonVersion: String = version,
    val mandatory: Boolean = false,
    val versionCode: Long? = null,
)

/**
 * 应用更新检查：读取 GitHub Releases API 中最新有清单资产的公开 Release，并与当前版本比较。
 *
 * 清单是一份 UTF-8 JSON（字段说明见 [parseManifest]）：
 * `{"version": "1.0.1", "url": "https://…", "notes": "…"}`
 *
 * 版本号按点分段比较：两段都是数字时按数值比较，否则按字符串比较。当前版本的构建类型后缀
 * （-debug）与 CI 构建元数据（+提交号）不参与比较。所有网络与响应错误统一抛 [IOException]，
 * 消息即为可直接展示给用户的原因。
 */
internal object AppUpdateChecker {

    /** GitHub API 返回公开 Release，包含 prerelease；不返回 draft。 */
    const val RELEASES_API_URL: String =
        "https://api.github.com/repos/${MapleBrand.SOURCE_REPOSITORY}/releases?per_page=100&sort=created&direction=desc"

    val isConfigured: Boolean get() = RELEASES_API_URL.isNotBlank()

    /**
     * 查询公开 Release 列表，选择最新带有效 update.json 资产的版本，再请求该清单。
     * 没有清单的标签/Release 会被跳过；清单下载失败时依次改走 GitHub 加速前缀。
     */
    fun fetchLatest(releasesApiUrl: String = RELEASES_API_URL): AppLatestRelease {
        if (releasesApiUrl.isBlank()) {
            throw IOException(
                AppStrings.get(R.string.maple_settings_update_source_missing, "未配置更新源"),
            )
        }
        val manifestUrl = fetchReleaseManifestUrl(releasesApiUrl)
        var firstFailure: IOException? = null
        downloadCandidates(manifestUrl).forEach { url ->
            try {
                return fetchManifestFrom(url)
            } catch (failure: IOException) {
                if (firstFailure == null) firstFailure = failure
            }
        }
        throw firstFailure ?: IOException(AppStrings.get(R.string.maple_settings_update_source_missing, "未配置更新源"))
    }

    /** 官方地址在前；github.com 上的地址再追加各加速前缀，内容仍由大小与 SHA-256 校验。 */
    fun downloadCandidates(url: String): List<String> =
        if (url.startsWith("https://github.com/")) {
            listOf(url) + GITHUB_MIRROR_PREFIXES.map { prefix -> prefix + url }
        } else {
            listOf(url)
        }

    private fun fetchReleaseManifestUrl(releasesApiUrl: String): String {
        val request = Request.Builder()
            .url(releasesApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", MapleBrand.USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) {
                throw IOException(
                    AppStrings.get(R.string.maple_update_none_published, "还没有发布的版本"),
                )
            }
            if (!response.isSuccessful) {
                throw IOException(
                    AppStrings.get(
                        R.string.maple_update_err_release_api_http,
                        "GitHub Release 列表请求失败（HTTP %1\$d）",
                        response.code,
                    ),
                )
            }
            return parseReleaseManifestUrl(response.body.string())
        }
    }

    /** 跳过没有 update.json 或下载地址不属于本仓库 Release 的条目。 */
    fun parseReleaseManifestUrl(raw: String): String {
        val releases = runCatching { JSONArray(raw) }.getOrElse {
            throw IOException(
                AppStrings.get(
                    R.string.maple_update_err_release_api_json,
                    "GitHub Release 列表不是有效的 JSON",
                ),
                it,
            )
        }
        val releasePrefix = "${MapleBrand.SOURCE_URL}/releases/download/"
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft", false)) continue
            val assets = release.optJSONArray("assets") ?: continue
            for (assetIndex in 0 until assets.length()) {
                val asset = assets.optJSONObject(assetIndex) ?: continue
                if (!asset.optString("name").equals("update.json", ignoreCase = true)) continue
                val url = asset.optString("browser_download_url").trim()
                if (url.startsWith(releasePrefix) && url.endsWith("/update.json")) {
                    return url
                }
            }
        }
        throw IOException(AppStrings.get(R.string.maple_update_none_published, "还没有发布的版本"))
    }

    private fun fetchManifestFrom(manifestUrl: String): AppLatestRelease {
        val request = Request.Builder()
            .url(manifestUrl)
            .header("Accept", "application/json")
            .header("User-Agent", MapleBrand.USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(
                    AppStrings.get(
                        R.string.maple_settings_update_err_http,
                        "更新清单请求失败（HTTP %1\$d）",
                        response.code,
                    ),
                )
            }
            return parseManifest(response.body.string())
        }
    }

    /**
     * 解析发布清单：
     * - `version`（必填）：最新版本号，可带 v 前缀，如 `1.0.1` / `v1.0.1`；
     * - `url`（必填）：安装包的 https 地址；应用内下载安装，下载失败时也可用浏览器打开；
     * - `notes`（可选）：更新说明纯文本，显示在“发现新版本”对话框里；
     * - `size`（可选）：安装包字节数，正整数；
     * - `version_code`（可选）：Android 内部版本号，用于同版本名的增量更新；
     * - `sha256`（可选）：安装包 SHA-256，64 位十六进制，大小写不限。
     * 可选字段给了但格式不对时整份清单判为无效，而不是悄悄跳过校验。
     */
    fun parseManifest(raw: String): AppLatestRelease {
        val json = runCatching { JSONObject(raw) }
            .getOrElse {
                throw IOException(
                    AppStrings.get(
                        R.string.maple_settings_update_err_invalid_json,
                        "更新清单不是有效的 JSON",
                    ),
                    it,
                )
            }
        val version = json.optString("version").trim().removePrefix("v")
        val url = json.optString("url").trim()
        if (version.isEmpty() || url.isEmpty()) {
            throw IOException(
                AppStrings.get(
                    R.string.maple_settings_update_err_missing_fields,
                    "更新清单缺少 version 或 url",
                ),
            )
        }
        val size = if (json.isNull("size")) {
            null
        } else {
            val value = json.opt("size")
            val parsed = when (value) {
                is Number -> value.toDouble().takeIf { it == Math.floor(it) }?.toLong()
                is String -> value.trim().toLongOrNull()
                else -> null
            }
            parsed?.takeIf { it > 0L } ?: throw IOException(
                AppStrings.get(R.string.maple_update_err_manifest_size, "更新清单的 size 不是正整数"),
            )
        }
        val sha256 = if (json.isNull("sha256")) {
            null
        } else {
            json.optString("sha256").trim().lowercase().takeIf { it.isNotEmpty() }?.also { digest ->
                if (!SHA256_PATTERN.matches(digest)) {
                    throw IOException(
                        AppStrings.get(R.string.maple_update_err_manifest_sha256, "更新清单的 sha256 不是 64 位十六进制"),
                    )
                }
            }
        }
        val versionCode = if (json.isNull("version_code")) null else {
            json.opt("version_code").toString().toLongOrNull()?.takeIf { it in 1..2_100_000_000L }
                ?: throw IOException(AppStrings.get(
                    R.string.maple_update_err_manifest_version_code, "更新清单的 version_code 不是有效的 Android 版本号",
                ))
        }
        return AppLatestRelease(
            version = version,
            url = url,
            notes = json.optString("notes").trim(),
            size = size,
            sha256 = sha256,
            versionCode = versionCode,
        )
    }

    fun isNewer(latest: AppLatestRelease, current: String, currentVersionCode: Long): Boolean {
        if (isNewer(latest.comparisonVersion, current)) return true
        // 不用内部构建号覆盖版本降级判断。
        val currentName = current.removePrefix("v").substringBefore('+').substringBefore('-')
        return latest.versionCode != null &&
            !isNewer(currentName, latest.comparisonVersion) && latest.versionCode > currentVersionCode
    }

    fun isNewer(latest: String, current: String): Boolean {
        val latestParts = latest.removePrefix("v").split('.')
        val currentParts =
            current.removePrefix("v").substringBefore('+').substringBefore('-').split('.')
        for (index in 0 until maxOf(latestParts.size, currentParts.size)) {
            val latestPart = latestParts.getOrNull(index) ?: "0"
            val currentPart = currentParts.getOrNull(index) ?: "0"
            val latestNumber = latestPart.toIntOrNull()
            val currentNumber = currentPart.toIntOrNull()
            if (latestNumber != null && currentNumber != null) {
                if (latestNumber != currentNumber) return latestNumber > currentNumber
            } else {
                val compared = latestPart.compareTo(currentPart)
                if (compared != 0) return compared > 0
            }
        }
        return false
    }

    private val SHA256_PATTERN = Regex("[0-9a-f]{64}")

    /** 与 Linux 环境下载共用同一组 GitHub 加速前缀。 */
    private val GITHUB_MIRROR_PREFIXES: List<String> get() = GithubReleaseMirrors.PREFIXES

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}
