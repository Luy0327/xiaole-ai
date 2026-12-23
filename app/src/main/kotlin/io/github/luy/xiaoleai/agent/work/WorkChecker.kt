package io.github.luy.xiaoleai.agent.work

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.luy.xiaoleai.agent.media.AgentImageCodec
import io.github.luy.xiaoleai.agent.model.provider.AgentModelClient
import io.github.luy.xiaoleai.data.model.WorkVersion
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.json.JSONObject
import org.json.JSONTokener

internal sealed interface WorkCheckOutcome {
    data class Loaded(
        val report: JSONObject,
        val script: JSONObject?,
        val errors: List<String>,
        val screenshot: AgentModelClient.ModelImage?,
    ) : WorkCheckOutcome

    data class Unavailable(val reason: String) : WorkCheckOutcome
}

/**
 * 在私有离屏 WebView 里运行一个作品版本：
 * 页面加载后收集控制台与加载错误、页面尺寸，按需执行调用方给的脚本，并附一张当前画面截图。
 * 不接触用户正在打开的作品，也不写入作品数据。
 */
internal class WorkChecker(
    context: Context,
    private val cancelled: () -> Boolean = { false },
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    fun check(
        workId: String,
        version: WorkVersion,
        waitMs: Int,
        script: String?,
        seedData: Map<String, String> = emptyMap(),
    ): WorkCheckOutcome = synchronized(lock) {
        runCheck(workId, version, waitMs.coerceIn(0, MAX_WAIT_MS), script, seedData)
    }

    private fun runCheck(
        workId: String,
        version: WorkVersion,
        waitMs: Int,
        script: String?,
        seedData: Map<String, String>,
    ): WorkCheckOutcome {
        val metrics = appContext.resources.displayMetrics
        val widthDp = (metrics.widthPixels / metrics.density).coerceAtLeast(320f)
        val pageReady = CompletableFuture<Boolean>()
        val evaluation = CompletableFuture<Pair<JSONObject?, Bitmap?>>()
        val consoleErrors = Collections.synchronizedList(mutableListOf<String>())
        var host: WorkCheckHost? = null

        mainHandler.post {
            try {
                val stage = WorkCheckHost(appContext, widthDp)
                host = stage
                val view = stage.view
                view.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                }
                val files = version.files.associate { it.path to it.content }
                val hostName = WorkWeb.checkHost(workId)
                view.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                            addError(consoleErrors, "${message.message()} (${message.sourceId()}:${message.lineNumber()})")
                        }
                        return true
                    }
                }
                view.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                        WorkWeb.serve(
                            request.url.toString(),
                            hostName,
                            files,
                            WorkWeb.localStorageSeedScript(seedData, replace = true),
                        )

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.url.host != hostName

                    override fun onPageFinished(view: WebView, url: String) {
                        pageReady.complete(true)
                    }

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        addError(consoleErrors, "load error ${error.errorCode}: ${error.description} ${request.url}")
                        if (request.isForMainFrame) {
                            pageReady.completeExceptionally(IllegalStateException("main frame failed to load"))
                        }
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: WebResourceRequest,
                        errorResponse: WebResourceResponse,
                    ) {
                        addError(consoleErrors, "HTTP ${errorResponse.statusCode} ${request.url}")
                    }
                }
                view.loadUrl(WorkWeb.checkUrl(workId))
            } catch (failure: Throwable) {
                pageReady.completeExceptionally(failure)
            }
        }

        try {
            await(pageReady, PAGE_LOAD_TIMEOUT_MS) ?: return WorkCheckOutcome.Unavailable("cancelled")
            waitWithCancellation(waitMs)
            if (cancelled()) return WorkCheckOutcome.Unavailable("cancelled")
            val scriptCode = reportScript(script)
            mainHandler.post {
                try {
                    val stage = host ?: error("check host closed before evaluation")
                    stage.view.evaluateJavascript(scriptCode) { raw ->
                        val decoded = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
                        val report = decoded?.let { runCatching { JSONObject(it) }.getOrNull() }
                        mainHandler.postDelayed({
                            val bitmap = runCatching { stage.snapshot() }.getOrNull()
                            evaluation.complete(report to bitmap)
                        }, FRAME_DELAY_MS)
                    }
                } catch (failure: Throwable) {
                    evaluation.completeExceptionally(failure)
                }
            }
            val (report, bitmap) = await(evaluation, EVALUATION_TIMEOUT_MS)
                ?: return WorkCheckOutcome.Unavailable("cancelled")
            if (report == null) return WorkCheckOutcome.Unavailable("script evaluation returned no report")
            val errors = synchronized(consoleErrors) { consoleErrors.toList() }
            return WorkCheckOutcome.Loaded(
                report = report,
                script = report.optJSONObject("script"),
                errors = errors,
                screenshot = encodeScreenshot(bitmap),
            )
        } catch (_: TimeoutException) {
            return WorkCheckOutcome.Unavailable("timed out")
        } catch (failure: Exception) {
            return WorkCheckOutcome.Unavailable(failure.message ?: failure.javaClass.simpleName)
        } finally {
            // 关闭时先停掉渲染，再让最新的帧被回收。
            mainHandler.post {
                runCatching { host?.close() }
                host = null
            }
        }
    }

    private fun reportScript(script: String?): String {
        val body = script?.takeIf { it.isNotBlank() } ?: "return null;"
        return """
(function() {
  var de = document.documentElement, b = document.body || de;
  var storage;
  try { localStorage.setItem('__xiaole_probe', '1'); localStorage.removeItem('__xiaole_probe'); storage = true; }
  catch (e) { storage = String(e); }
  var out = {
    page: {
      title: document.title || '',
      viewport: [innerWidth, innerHeight],
      content: [Math.max(de.scrollWidth, b.scrollWidth), Math.max(de.scrollHeight, b.scrollHeight)],
      nodes: document.querySelectorAll('*').length,
      storage: storage
    },
    script: null
  };
  try {
    var value = (function() {
$body
    }).call(null);
    if (value === undefined) value = null;
    out.script = { ok: true, value: value };
  } catch (e) {
    out.script = { ok: false, error: String((e && e.stack) || e) };
  }
  return JSON.stringify(out);
})()
        """.trimIndent()
    }

    private fun encodeScreenshot(bitmap: Bitmap?): AgentModelClient.ModelImage? {
        if (bitmap == null) return null
        return try {
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }
            if (bytes.isEmpty()) null else AgentImageCodec.fromBytes(bytes, source = "work_check")
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** 等待 future，期间响应取消；超时抛出 [TimeoutException]，取消返回 null。 */
    private fun <T> await(future: CompletableFuture<T>, timeoutMs: Long): T? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (true) {
            if (cancelled()) return null
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0L) throw TimeoutException()
            try {
                return future.get(minOf(remaining, POLL_MS), TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                // 继续轮询，检查取消与总超时。
            }
        }
    }

    private fun waitWithCancellation(waitMs: Int) {
        val deadline = SystemClock.elapsedRealtime() + waitMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (cancelled()) return
            val remaining = deadline - SystemClock.elapsedRealtime()
            Thread.sleep(minOf(50L, remaining).coerceAtLeast(1L))
        }
    }

    private fun addError(errors: MutableList<String>, message: String) {
        synchronized(errors) {
            if (errors.size < MAX_ERRORS) errors += message.take(MAX_ERROR_CHARS)
        }
    }

    private companion object {
        val lock = Any()
        const val PAGE_LOAD_TIMEOUT_MS = 12_000L
        const val EVALUATION_TIMEOUT_MS = 6_000L
        const val FRAME_DELAY_MS = 160L
        const val POLL_MS = 100L
        const val MAX_WAIT_MS = 3_000
        const val MAX_ERRORS = 20
        const val MAX_ERROR_CHARS = 400
    }
}
