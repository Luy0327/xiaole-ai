package io.github.luy.xiaoleai.ui.components.work

import android.annotation.SuppressLint
import android.content.Context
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
import io.github.luy.xiaoleai.agent.work.WorkWeb
import io.github.luy.xiaoleai.data.model.WorkVersion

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
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                WorkWeb.serve(request.url.toString(), originHost, files)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != originHost
        }
    }

    fun load(workId: String, version: WorkVersion) {
        if (loadedVersionId == version.id) return
        loadedVersionId = version.id
        files = version.files.associate { it.path to it.content }
        originHost = WorkWeb.originHost(workId)
        loadUrl(WorkWeb.url(workId))
    }

    fun release() {
        loadedVersionId = null
        files = emptyMap()
        runCatching { stopLoading() }
        runCatching { destroy() }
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
