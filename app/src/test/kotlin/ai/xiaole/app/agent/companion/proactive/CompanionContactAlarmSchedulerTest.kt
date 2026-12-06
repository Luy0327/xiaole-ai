package ai.xiaole.app.agent.companion.proactive

import org.junit.Assert.assertEquals
import org.junit.Test

class CompanionContactAlarmSchedulerTest {
    @Test
    fun nextCheckUsesCooldownHoursAndClampsToSafeRange() {
        val now = 1_000_000L
        assertEquals(now + 4 * 60 * 60_000L, CompanionContactAlarmScheduler.nextCheckAt(now, 4))
        assertEquals(now + 60 * 60_000L, CompanionContactAlarmScheduler.nextCheckAt(now, 0))
        assertEquals(now + 24 * 60 * 60_000L, CompanionContactAlarmScheduler.nextCheckAt(now, 99))
    }
}
