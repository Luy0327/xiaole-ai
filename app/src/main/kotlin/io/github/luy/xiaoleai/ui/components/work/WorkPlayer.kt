package io.github.luy.xiaoleai.ui.components.work

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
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
import io.github.luy.xiaoleai.data.repository.WorkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

private const val STORAGE_BRIDGE = "XiaoleWorkStorage"

/** 本进程内已注入过备份种子的作品；之后进出页面或切换版本不再重复注入。 */
private val seededWorks: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

/**
 * 作品播放器：按作品版本的文件清单提供 https 来源，拦截所有请求，只服务当前版本里的文件。
 * 外部资源请求直接拒绝，作品离线也能打开。
 * 页面 localStorage 的改动每 1.5 秒（以及页面隐藏/离开时）镜像到 work_data 表，供整库备份恢复；
 * 打开作品时把已备份的数据作为 localStorage 种子注入（只在键不存在时写入）。
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class WorkPlayerView(context: Context) : WebView(context) {
    private var files: Map<String, String> = emptyMap()
    private var originHost: String = ""
    private var workId: String = ""
    private var loadedVersionId: String? = null
    private var seedHtml: String = ""
    private var lastSavedJson: String? = null

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = false
        addJavascriptInterface(StorageBridge(), STORAGE_BRIDGE)
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                WorkWeb.serve(request.url.toString(), originHost, files, storageScript())

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != originHost
        }
    }

    fun load(workId: String, version: WorkVersion, seedData: Map<String, String> = emptyMap()) {
        if (loadedVersionId == version.id) return
        val firstLoadForWork = this.workId != workId
        this.workId = workId
        loadedVersionId = version.id
        files = version.files.associate { it.path to it.content }
        originHost = WorkWeb.originHost(workId)
        if (firstLoadForWork) {
            val shouldSeed = seedData.isNotEmpty() && seededWorks.add(workId)
            seedHtml = if (shouldSeed) WorkWeb.localStorageSeedScript(seedData) else ""
            lastSavedJson = null
        } else {
            // 同一作品内切换版本不再注入种子：本地 localStorage 已是用户最新数据，避免复活已删除的键。
            seedHtml = ""
        }
        loadUrl(WorkWeb.url(workId))
    }

    fun release() {
        loadedVersionId = null
        files = emptyMap()
        runCatching { stopLoading() }
        runCatching { destroy() }
    }

    private fun storageScript(): String {
        if (workId.isEmpty()) return ""
        return seedHtml + """
<script>
(function(){
  function dump() {
    try {
      var o = {};
      for (var i = 0; i < localStorage.length; i++) {
        var k = localStorage.key(i);
        o[k] = localStorage.getItem(k);
      }
      return JSON.stringify(o);
    } catch (e) { return null; }
  }
  var lastSent = null;
  function save() {
    try {
      var d = dump();
      if (!d || d === lastSent) return;
      lastSent = d;
      if (window.$STORAGE_BRIDGE) window.$STORAGE_BRIDGE.save(d);
    } catch (e) {}
  }
  setInterval(save, 1500);
  window.addEventListener('pagehide', save);
  document.addEventListener('visibilitychange', function(){ if (document.visibilityState === 'hidden') save(); });
})();
</script>
        """.trimIndent()
    }

    /** 页面脚本在 JavaBridge 线程调用；按规范化后的 JSON 去重后整份替换 work_data。 */
    private inner class StorageBridge {
        @JavascriptInterface
        fun save(payload: String) {
            val raw = runCatching { JSONObject(payload) }.getOrNull() ?: return
            val keys = raw.keys().asSequence().toList().sorted()
            val normalized = JSONObject()
            val values = LinkedHashMap<String, String>()
            for (key in keys) {
                val value = raw.opt(key) as? String ?: continue
                normalized.put(key, value)
                values[key] = value
            }
            val json = normalized.toString()
            if (json == lastSavedJson) return
            val id = workId
            if (id.isEmpty()) return
            lastSavedJson = json
            runCatching {
                runBlocking(Dispatchers.IO) { WorkRepository.replaceData(id, values) }
            }
        }
    }
}

@Composable
internal fun WorkPlayer(
    workId: String,
    version: WorkVersion,
    seedData: Map<String, String> = emptyMap(),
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
        update = { it.load(workId, version, seedData) },
    )
}
