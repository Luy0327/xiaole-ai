package ai.xiaole.app.ui.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import ai.xiaole.app.XiaoleApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Check that native Skia evaluates AGSL, rather than silently dropping a glass mask. */
@RunWith(RobolectricTestRunner::class)
@Config(application = XiaoleApp::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditShaderCanvasTest {
    @Test
    fun nativeRasterCanvasEvaluatesRuntimeShaderWhenExplicitlyEnabled() {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        Canvas::class.java.getMethod("setHwFeaturesInSwModeEnabled", Boolean::class.javaPrimitiveType)
            .invoke(canvas, true)
        val shader = RuntimeShader("""
            half4 main(float2 p) {
                return p.x < 4.0 ? half4(1, 0, 0, 1) : half4(0, 0, 1, 1);
            }
        """.trimIndent())
        canvas.drawRect(0f, 0f, 8f, 8f, Paint().apply { this.shader = shader })
        assertEquals(Color.RED, bitmap.getPixel(1, 4))
        assertEquals(Color.BLUE, bitmap.getPixel(6, 4))
    }
}
