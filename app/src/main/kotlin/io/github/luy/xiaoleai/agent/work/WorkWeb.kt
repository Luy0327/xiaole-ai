package io.github.luy.xiaoleai.agent.work

import android.net.Uri
import android.webkit.WebResourceResponse
import io.github.luy.xiaoleai.data.model.WorkFiles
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

    /** 只服务当前版本文件清单里的文件；其他来源、缺失文件返回明确的拒绝状态。 */
    fun serve(url: String, originHost: String, files: Map<String, String>): WebResourceResponse {
        val parsed = Uri.parse(url)
        if (parsed.host != originHost) return denied(403, "Forbidden", "Not available offline")
        val path = parsed.path.orEmpty().trimStart('/').ifEmpty { ENTRY }
        val content = files[path] ?: return denied(404, "Not Found", "Not found")
        return WebResourceResponse(
            mimeType(path),
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)),
        )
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
