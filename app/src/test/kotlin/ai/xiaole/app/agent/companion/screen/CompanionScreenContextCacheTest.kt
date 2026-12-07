package ai.xiaole.app.agent.companion.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionScreenContextCacheTest {
    private var now = 10_000L
    private var currentGeneration = 7L
    private val cache = CompanionScreenContextCache(
        isGenerationCurrent = { it == currentGeneration },
        clock = { now },
        ttlMillis = 100L,
    )

    @Test
    fun exposesOnlyWhitelistedHostMetadata() {
        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.VIRTUAL,
            displayId = 4,
            screenWidth = 1080,
            screenHeight = 2400,
            foregroundAppPresent = true,
            observationSource = CompanionScreenContextCache.ObservationSource.ACCESSIBILITY,
            uiTreeAvailable = true,
            screenshotRequested = true,
            screenshotAvailable = true,
        )

        val result = cache.read()
        assertTrue(result.getBoolean("available"))
        assertEquals("virtual", result.getString("canvas"))
        assertEquals(4, result.getInt("display_id"))
        assertEquals(1080, result.getInt("screen_width"))
        assertEquals(2400, result.getInt("screen_height"))
        assertTrue(result.getBoolean("foreground_app_present"))
        assertEquals("accessibility", result.getString("observation_source"))
        assertTrue(result.getBoolean("ui_tree_available"))
        assertTrue(result.getBoolean("screenshot_requested"))
        assertTrue(result.getBoolean("screenshot_available"))
        assertEquals(0, result.getLong("age_ms"))
        assertFalse(result.has("package_name"))
        assertFalse(result.has("window_title"))
        assertFalse(result.has("ui_nodes"))
        assertFalse(result.has("screenshot"))
        assertFalse(result.has("path"))
        assertFalse(result.has("url"))
    }

    @Test
    fun refusesMissingOrNonCurrentGeneration() {
        cache.replace(
            generation = null,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        assertFalse(cache.read().getBoolean("available"))

        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        currentGeneration = 8L
        assertFalse(cache.read().getBoolean("available"))
        assertFalse(cache.read().getBoolean("available"))
    }

    @Test
    fun generationInvalidatedDuringProjectionCannotReturnContext() {
        var checks = 0
        val guardedCache = CompanionScreenContextCache(
            isGenerationCurrent = {
                checks++
                checks <= 3
            },
            clock = { now },
            ttlMillis = 100L,
        )
        guardedCache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )

        assertFalse(guardedCache.read().getBoolean("available"))
    }

    @Test
    fun failureAndInvalidDimensionsClearPreviousSnapshot() {
        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        cache.replace(
            generation = 7L,
            successful = false,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = true,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        assertFalse(cache.read().getBoolean("available"))

        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 0,
            screenHeight = 200,
            foregroundAppPresent = true,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        assertFalse(cache.read().getBoolean("available"))
    }

    @Test
    fun expiresAtTtlAndClearsExplicitly() {
        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        now += 99L
        assertTrue(cache.read().getBoolean("available"))
        now += 1L
        assertFalse(cache.read().getBoolean("available"))

        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        cache.clear()
        assertFalse(cache.read().getBoolean("available"))
    }

    @Test
    fun invalidClockRollbackInvalidatesSnapshot() {
        cache.replace(
            generation = 7L,
            successful = true,
            canvas = CompanionScreenContextCache.Canvas.MAIN,
            displayId = 0,
            screenWidth = 100,
            screenHeight = 200,
            foregroundAppPresent = false,
            observationSource = null,
            uiTreeAvailable = false,
            screenshotRequested = false,
            screenshotAvailable = false,
        )
        now -= 1L
        assertFalse(cache.read().getBoolean("available"))
    }
}
