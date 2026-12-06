/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.memory.assertions

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemorySummaryAutomationTest {
    @Test
    fun runsAtMostOncePerDay() {
        val today = LocalDate.of(2026, 12, 6)

        assertTrue(MemorySummaryAutomation.shouldRun(today.toString(), null))
        assertTrue(MemorySummaryAutomation.shouldRun(today.toString(), "2026-12-05"))
        assertFalse(MemorySummaryAutomation.shouldRun(today.toString(), "2026-12-06"))
    }
}
