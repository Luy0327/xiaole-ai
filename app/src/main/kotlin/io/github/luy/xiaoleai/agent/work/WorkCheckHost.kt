package io.github.luy.xiaoleai.agent.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.webkit.WebView
import io.github.luy.xiaoleai.agent.browser.BrowserLiveSurfaceHost
import java.io.Closeable

/**
 * 作品检查用的私有渲染面：一个不显示的 VirtualDisplay + Presentation + WebView，
 * 和 widget 的离屏检查同样不占用用户正在看的画面。保留最新一帧，供检查结果附上截图。
 */
internal class WorkCheckHost(context: Context, widthDp: Float) : Closeable {
    private val stage = BrowserLiveSurfaceHost()
    private val frames = ImageReader.newInstance(widthDp.toInt().coerceAtLeast(64), VIEWPORT_HEIGHT, PixelFormat.RGBA_8888, 2)
    private var ownedView: WebView? = null
    private var latestFrame: Bitmap? = null

    val view: WebView get() = checkNotNull(ownedView)

    init {
        check(Looper.myLooper() == Looper.getMainLooper())
        try {
            frames.setOnImageAvailableListener({ reader ->
                val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    if (ownedView != null) {
                        val bitmap = decodeImageToBitmap(image) ?: return@setOnImageAvailableListener
                        latestFrame?.recycle()
                        latestFrame = bitmap
                    }
                } finally {
                    runCatching { image.close() }
                }
            }, Handler(Looper.getMainLooper()))
            check(
                stage.attachSurfaceOnMain(
                    context, frames.surface, frames.width, frames.height, DisplayMetrics.DENSITY_DEFAULT, null,
                ),
            ) { "The private WebView rendering surface did not start" }
            val webView = WebView(checkNotNull(stage.presentationContext))
            ownedView = webView
            check(
                stage.attachSurfaceOnMain(
                    context, frames.surface, frames.width, frames.height, DisplayMetrics.DENSITY_DEFAULT, webView,
                ),
            ) { "The private WebView rendering surface did not attach" }
            webView.onResume()
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    /** 返回最新一帧的副本；必须在主线程调用，调用方负责回收。 */
    fun snapshot(): Bitmap? {
        check(Looper.myLooper() == Looper.getMainLooper())
        return latestFrame?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, false)
    }

    override fun close() {
        val webView = ownedView
        ownedView = null
        stage.detachOnMain(webView)
        webView?.let {
            runCatching { it.stopLoading() }
            runCatching { it.onPause() }
            runCatching { it.destroy() }
        }
        frames.setOnImageAvailableListener(null, null)
        frames.close()
        latestFrame?.let { if (!it.isRecycled) it.recycle() }
        latestFrame = null
    }

    private fun decodeImageToBitmap(image: Image): Bitmap? {
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return null
        // 与 VirtualDisplayController 一致：优先 HardwareBuffer，避免不同 ROM 的行尾 padding 差异。
        runCatching {
            image.hardwareBuffer?.use { hb ->
                val wrapped = Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB))
                if (wrapped != null) {
                    try {
                        return wrapped.copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        if (!wrapped.isRecycled) wrapped.recycle()
                    }
                }
            }
        }
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer ?: return null
        buffer.rewind()
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride <= 0) return null
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        if (paddedWidth < width) return null
        val requiredBytes = paddedWidth * height * 4
        val safeHeight = if (buffer.remaining() >= requiredBytes) {
            height
        } else {
            (buffer.remaining() / (paddedWidth * 4)).coerceAtMost(height)
        }
        if (safeHeight <= 0) return null
        val rawBitmap = Bitmap.createBitmap(paddedWidth, safeHeight, Bitmap.Config.ARGB_8888)
        rawBitmap.copyPixelsFromBuffer(buffer)
        return if (paddedWidth == width && safeHeight == height) {
            rawBitmap
        } else {
            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, safeHeight)
            rawBitmap.recycle()
            cropped
        }
    }

    private companion object {
        const val VIEWPORT_HEIGHT = 720
    }
}
