package io.github.luy.xiaoleai.ui.components.work

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.github.luy.xiaoleai.data.model.WorkFiles
import io.github.luy.xiaoleai.data.model.WorkVersion
import java.io.ByteArrayInputStream

private const val WORK_ORIGIN_SUFFIX = "work.xiaole.invalid"

/**
 * 作品在 WebView 里的来源。每个作品用独立子域，localStorage / IndexedDB 按作品隔离，
 * 换版本和恢复旧版时来源不变，用户数据因此保留。
 */
internal fun workPlayerOrigin(workId: String): String {
    val label = workId.lowercase().filter { it.isLetterOrDigit() || it == '-' }.take(48).ifEmpty { "work" }
    return "https://$label.$WORK_ORIGIN_SUFFIX"
}

/**
 * 作品播放器：按作品版本的文件清单提供 https 来源，拦截所有请求，只服务当前版本里的文件。
 * 外部资源请求直接拒绝，作品离线也能打开。
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class WorkPlayerView(context: Context) : WebView(context) {
    private var files: Map<String, String> = emptyMap()
    private var originHost: String = ""
    private var loadedVersionId: String? = null

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url
                if (url.host == originHost) return serve(url.toString())
                return denied("Forbidden")
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != originHost
        }
    }

    fun load(workId: String, version: WorkVersion) {
        if (loadedVersionId == version.id) return
        loadedVersionId = version.id
        files = version.files.associate { it.path to it.content }
        originHost = workPlayerOrigin(workId).removePrefix("https://")
        loadUrl("https://$originHost/${WorkFiles.ENTRY_FILE}")
    }

    fun release() {
        loadedVersionId = null
        files = emptyMap()
        runCatching { stopLoading() }
        runCatching { destroy() }
    }

    private fun serve(url: String): WebResourceResponse {
        val path = Uri.parse(url).path.orEmpty().trimStart('/').ifEmpty { WorkFiles.ENTRY_FILE }
        val content = files[path] ?: return denied("Not Found")
        return WebResourceResponse(
            mimeType(path),
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)),
        )
    }

    private fun denied(reason: String): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        reason,
        emptyMap(),
        ByteArrayInputStream("Not available offline".toByteArray(Charsets.UTF_8)),
    )

    private fun mimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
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

@Composable
internal fun WorkPlayer(
    workId: String,
    version: WorkVersion,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = remember(workId) { WorkPlayerView(context) }
    DisposableEffect(view) {
        onDispose { view.release() }
    }
    AndroidView(
        factory = { view },
        modifier = modifier,
        update = { it.load(workId, version) },
    )
}
