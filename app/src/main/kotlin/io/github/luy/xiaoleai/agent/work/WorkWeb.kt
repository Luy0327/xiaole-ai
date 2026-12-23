package io.github.luy.xiaoleai.agent.work

import android.net.Uri
import android.webkit.WebResourceResponse
import io.github.luy.xiaoleai.data.model.WorkFiles
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * 作品的网页来源与文件响应。
 *
 * 每个作品一个独立子域 `https://<workId>.work.xiaole.invalid/`，localStorage / IndexedDB
 * 按作品隔离；换版本和恢复旧版时来源不变，作品数据因此保留。所有请求由本应用的文件清单回答，
 * 不访问网络，作品离线也能运行。
 */
internal object WorkWeb {
    private const val ORIGIN_SUFFIX = "work.xiaole.invalid"
    const val ENTRY = WorkFiles.ENTRY_FILE

    fun origin(workId: String): String = "https://${originHost(workId)}"

    fun originHost(workId: String): String {
        val label = workId.lowercase().filter { it.isLetterOrDigit() || it == '-' }.take(48).ifEmpty { "work" }
        return "$label.$ORIGIN_SUFFIX"
    }

    fun url(workId: String, path: String = ENTRY): String = "${origin(workId)}/$path"

    /** 检查/验证使用独立子域，隔离 localStorage，避免检查脚本改到用户的作品数据。 */
    fun checkHost(workId: String): String = "check-${originHost(workId)}"

    fun checkUrl(workId: String, path: String = ENTRY): String = "https://${checkHost(workId)}/$path"

    /**
     * 把备份里恢复的作品数据作为 localStorage 种子注入页面：只在页面 localStorage 还没有该键时写入，
     * 不覆盖同设备上更新的数据。
     */
    fun localStorageSeedScript(seed: Map<String, String>, replace: Boolean = false): String {
        if (seed.isEmpty() && !replace) return ""
        val json = JSONObject(seed).toString().replace("</", "<\\/")
        val overwrite = if (replace) "localStorage.clear();" else ""
        val force = if (replace) "true" else "false"
        return "<script>(function(){try{$overwrite var s=$json;" +
            "if(!$force && localStorage.length > 0) return;" +
            "for(var k in s){(localStorage.getItem(k)===null) && localStorage.setItem(k,s[k]);}" +
            "}catch(e){}})();</script>"
    }

    /**
     * 只服务当前版本文件清单里的文件；其他来源、缺失文件返回明确的拒绝状态。
     * [headScript] 只注入到入口 HTML 的头部（用于 localStorage 种子与镜像脚本）。
     */
    fun serve(
        url: String,
        originHost: String,
        files: Map<String, String>,
        headScript: String? = null,
    ): WebResourceResponse {
        val parsed = Uri.parse(url)
        if (parsed.host != originHost) return denied(403, "Forbidden", "Not available offline")
        val path = parsed.path.orEmpty().trimStart('/').ifEmpty { ENTRY }
        val content = files[path] ?: return denied(404, "Not Found", "Not found")
        val body = if (headScript != null && path == ENTRY) injectHead(content, headScript) else content
        return WebResourceResponse(
            mimeType(path),
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
        )
    }

    private fun injectHead(html: String, script: String): String {
        val head = Regex("(?i)<head(?:\\s[^>]*)?>").find(html)
        if (head != null) {
            val index = head.range.last + 1
            return html.substring(0, index) + script + html.substring(index)
        }
        val doctype = Regex("(?i)<!doctype[^>]*>").find(html)
        if (doctype != null) {
            val index = doctype.range.last + 1
            return html.substring(0, index) + script + html.substring(index)
        }
        return script + html
    }

    private fun denied(status: Int, reason: String, body: String): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        status,
        reason,
        emptyMap(),
        ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
    )

    fun mimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "text/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/x-wav"
        "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "wasm" -> "application/wasm"
        else -> "text/plain"
    }
}
