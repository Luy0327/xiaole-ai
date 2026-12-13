package ai.xiaole.app.ui.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.MotionDurationScale
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/** Real Compose measurement, semantics and Android Canvas, shared only by UI audit tests. */
internal class ComposeAuditHost(
    val width: Int = 360,
    val height: Int = 720,
    fontScale: Float = 1f,
    motionScale: Float = 1f,
) : AutoCloseable {
    private val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    val activity: ComponentActivity = controller.get().apply {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
    }
    init { controller.setup().visible() }
    private val clock = BroadcastFrameClock()
    private var renderingFailure: Throwable? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock +
        CoroutineExceptionHandler { _, failure -> renderingFailure = failure } +
        object : MotionDurationScale { override val scaleFactor = motionScale })
    private val recomposer = Recomposer(scope.coroutineContext)
    private val density = Density(1f, fontScale)

    fun setContent(content: @Composable () -> Unit) {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        view.setContent {
            // Keep the catalog's declared squircle shape fallback. Glass masks still use
            // native raster AGSL below; GPU composition requires separate device evidence.
            CompositionLocalProvider(LocalDensity provides density, LocalSquircleEnabled provides false) { content() }
        }
        activity.setContentView(view)
        pump()
    }

    fun pump(frames: Int = 10) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(frames) {
            Snapshot.sendApplyNotifications()
            looper.idleFor(Duration.ofMillis(16))
            clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            val decor = activity.window.decorView
            fun force(view: View) {
                view.forceLayout()
                if (view is ViewGroup) repeat(view.childCount) { force(view.getChildAt(it)) }
            }
            force(decor)
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, width, height)
            looper.idle()
            renderingFailure?.let { throw it }
        }
    }

    fun nodes(unmerged: Boolean = false): List<SemanticsNode> {
        val nodes = mutableListOf<SemanticsNode>()
        fun visit(view: View) {
            if (view is AbstractComposeView) {
                val child = requireNotNull(view.getChildAt(0))
                val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                val method = if (unmerged) "getUnmergedRootSemanticsNode" else "getRootSemanticsNode"
                val root = owner.javaClass.getMethod(method).invoke(owner) as SemanticsNode
                fun add(node: SemanticsNode) { nodes += node; node.children.forEach(::add) }
                add(root)
            } else if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(activity.window.decorView)
        return nodes
    }

    fun screenshot(name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Android's API guard rejects AGSL on raster canvases by default. Native Skia can
        // evaluate it (AuditShaderCanvasTest verifies both output colors); enable it only
        // in this test host. This still does not exercise hardware backdrop composition.
        Canvas::class.java.getMethod("setHwFeaturesInSwModeEnabled", Boolean::class.javaPrimitiveType)
            .invoke(canvas, true)
        activity.window.decorView.draw(canvas)
        val file = File("build/reports/ui-audit/$name.png")
        requireNotNull(file.parentFile).mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    override fun close() {
        recomposer.cancel()
        scope.cancel()
        controller.pause().stop().destroy()
    }
}
