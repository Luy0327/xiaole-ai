package ai.xiaole.app.agent.companion.screen

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/**
 * Per-run, volatile projection of trusted host-owned screen metadata.
 * Never accepts rendered observation JSON, UI labels, image bytes, or paths.
 */
internal class CompanionScreenContextCache(
    private val isGenerationCurrent: (Long) -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) {
    private val cached = AtomicReference<Entry?>(null)

    fun replace(
        generation: Long?,
        successful: Boolean,
        canvas: Canvas,
        displayId: Int,
        screenWidth: Int,
        screenHeight: Int,
        foregroundAppPresent: Boolean,
        observationSource: ObservationSource?,
        uiTreeAvailable: Boolean,
        screenshotRequested: Boolean,
        screenshotAvailable: Boolean,
    ) {
        cached.set(null)
        if (!successful || generation == null || !isGenerationCurrent(generation)) return
        if (displayId < 0 || screenWidth <= 0 || screenHeight <= 0) return
        val now = clock()
        val entry = Entry(
            generation = generation,
            capturedAt = now,
            expiresAt = now + ttlMillis.coerceAtLeast(1L),
            canvas = canvas,
            displayId = displayId,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            foregroundAppPresent = foregroundAppPresent,
            observationSource = observationSource,
            uiTreeAvailable = uiTreeAvailable,
            screenshotRequested = screenshotRequested,
            screenshotAvailable = screenshotAvailable,
        )
        if (isGenerationCurrent(generation)) cached.set(entry)
    }

    fun read(): JSONObject {
        val entry = cached.get() ?: return unavailable()
        val now = clock()
        if (
            now < entry.capturedAt || now >= entry.expiresAt ||
            !isGenerationCurrent(entry.generation)
        ) {
            cached.compareAndSet(entry, null)
            return unavailable()
        }
        val projection = JSONObject()
            .put("available", true)
            .put("age_ms", now - entry.capturedAt)
            .put("canvas", entry.canvas.wireName)
            .put("display_id", entry.displayId)
            .put("screen_width", entry.screenWidth)
            .put("screen_height", entry.screenHeight)
            .put("foreground_app_present", entry.foregroundAppPresent)
            .put("observation_source", entry.observationSource?.wireName ?: JSONObject.NULL)
            .put("ui_tree_available", entry.uiTreeAvailable)
            .put("screenshot_requested", entry.screenshotRequested)
            .put("screenshot_available", entry.screenshotAvailable)
        if (!isGenerationCurrent(entry.generation)) {
            cached.compareAndSet(entry, null)
            return unavailable()
        }
        return projection
    }

    fun clear() {
        cached.set(null)
    }

    private fun unavailable(): JSONObject = JSONObject().put("available", false)

    private data class Entry(
        val generation: Long,
        val capturedAt: Long,
        val expiresAt: Long,
        val canvas: Canvas,
        val displayId: Int,
        val screenWidth: Int,
        val screenHeight: Int,
        val foregroundAppPresent: Boolean,
        val observationSource: ObservationSource?,
        val uiTreeAvailable: Boolean,
        val screenshotRequested: Boolean,
        val screenshotAvailable: Boolean,
    )

    enum class Canvas(val wireName: String) { MAIN("main"), VIRTUAL("virtual") }
    enum class ObservationSource(val wireName: String) { ACCESSIBILITY("accessibility"), UIAUTOMATOR("uiautomator") }
    companion object {
        const val DEFAULT_TTL_MILLIS = 30_000L
    }
}
