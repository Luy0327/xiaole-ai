package io.github.luy.xiaoleai.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DeviceQrScanner(modifier: Modifier, onCode: (String) -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val preview = remember(context) { TextureView(context) }
    val scope = rememberCoroutineScope()
    val reportCode by rememberUpdatedState(onCode)
    val reportError by rememberUpdatedState(onError)
    AndroidView(factory = { preview }, modifier = modifier)
    LifecycleResumeEffect(preview) {
        val scanner = PreviewCamera(preview, scope, { reportError() }, { reportCode(it) })
        preview.surfaceTextureListener = scanner
        preview.surfaceTexture?.let { scanner.onSurfaceTextureAvailable(it, preview.width, preview.height) }
        onPauseOrDispose {
            preview.surfaceTextureListener = null
            scanner.close()
        }
    }
}

internal fun decodeDeviceQr(frame: Bitmap, pixels: IntArray): String? {
    frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
    val source = RGBLuminanceSource(frame.width, frame.height, pixels)
    return try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null
    }
}

private class PreviewCamera(
    private val preview: TextureView,
    private val scope: CoroutineScope,
    private val onError: () -> Unit,
    private val onCode: (String) -> Unit,
) : TextureView.SurfaceTextureListener, CameraDevice.StateCallback() {
    private val context = preview.context
    private var camera: CameraDevice? = null
    private var surface: Surface? = null
    private var closed = false
    private var busy = false
    private var lastFrame = 0L
    private val frame = createBitmap(720, 720)
    private val pixels = IntArray(frame.width * frame.height)

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val manager = context.getSystemService(CameraManager::class.java) ?: return fail()
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return fail()
        try {
            val id = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
            } ?: return fail()
            val info = manager.getCameraCharacteristics(id)
            val size = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
                ?.getOutputSizes(SurfaceTexture::class.java)
                ?.minByOrNull { kotlin.math.abs(it.width - 1280) + kotlin.math.abs(it.height - 720) }
                ?: return fail()
            texture.setDefaultBufferSize(size.width, size.height)
            val sensor = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
            val ratio = size.width.toFloat() / size.height
            val pivotX = width / 2f
            val pivotY = height / 2f
            preview.setTransform(Matrix().apply {
                if (sensor % 180 == 0) setScale(ratio, 1f, pivotX, pivotY)
                else setScale(1f, ratio, pivotX, pivotY)
                postRotate(-90f * (preview.display?.rotation ?: 0), pivotX, pivotY)
            })
            surface = Surface(texture)
            manager.openCamera(id, context.mainExecutor, this)
        } catch (_: Exception) {
            fail()
        }
    }

    override fun onOpened(device: CameraDevice) {
        val target = surface ?: return device.close()
        camera = device
        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (closed) return session.close()
                try {
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(target)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }
                    session.setRepeatingRequest(request.build(), null, null)
                } catch (_: Exception) {
                    fail()
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) = fail()
        }
        try {
            device.createCaptureSession(
                SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(target)), context.mainExecutor, callback,
                ),
            )
        } catch (_: Exception) {
            fail()
        }
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        val now = SystemClock.elapsedRealtime()
        if (closed || busy || now - lastFrame < 250) return
        lastFrame = now
        preview.getBitmap(frame)
        busy = true
        scope.launch {
            val code = withContext(Dispatchers.Default) { decodeDeviceQr(frame, pixels) }
            busy = code != null
            if (!closed && code != null) onCode(code)
        }
    }

    override fun onDisconnected(device: CameraDevice) {
        device.close()
        fail()
    }

    override fun onError(device: CameraDevice, error: Int) = onDisconnected(device)

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        close()
        return true
    }

    private fun fail() {
        if (closed) return
        close()
        onError()
    }

    fun close() {
        closed = true
        camera?.close()
        surface?.release()
        surface = null
    }
}
