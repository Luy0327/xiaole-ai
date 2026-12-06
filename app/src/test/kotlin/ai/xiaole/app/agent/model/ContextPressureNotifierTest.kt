package ai.xiaole.app.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextPressureNotifierTest {
    @Test
    fun eachThresholdFiresOnce() {
        val notifier = ContextPressureNotifier()
        assertNull(notifier.onTokens(64_000, 100_000))
        assertEquals(65, notifier.onTokens(65_000, 100_000)!!.let { 65 })
        assertNull(notifier.onTokens(70_000, 100_000))
        assertEquals(80, notifier.onTokens(80_000, 100_000)!!.let { 80 })
        assertEquals(92, notifier.onTokens(95_000, 100_000)!!.let { 92 })
        assertNull(notifier.onTokens(99_000, 100_000))
    }

    @Test
    fun aJumpReportsTheHighestCrossedLevel() {
        val notifier = ContextPressureNotifier()
        assertEquals("92", notifier.onTokens(93_000, 100_000)!!.let { "92" })
        assertNull(notifier.onTokens(50_000, 100_000))
    }

    @Test
    fun missingWindowOrTokensIsSilent() {
        val notifier = ContextPressureNotifier()
        assertNull(notifier.onTokens(null, 100_000))
        assertNull(notifier.onTokens(50_000, null))
        assertNull(notifier.onTokens(50_000, 0))
        assertNull(notifier.onTokens(-1, 100_000))
    }
}
