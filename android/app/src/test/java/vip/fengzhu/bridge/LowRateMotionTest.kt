package vip.fengzhu.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LowRateMotionTest {
    @Test fun allUsersWakeOnTheSameTick() {
        for (now in 5_000L until 5_200L) {
            val wait = untilNextTick(now)
            assertTrue(wait in 1..LOW_RATE_TICK_MS)
            assertEquals(0L, (now + wait) % LOW_RATE_TICK_MS)
        }
    }

    @Test fun breathGoesUpAndBackWithoutAJump() {
        assertEquals(0f, breathPhase(0, 900), 0.001f)
        assertEquals(1f, breathPhase(900, 900), 0.001f)
        assertEquals(breathPhase(600, 900), breathPhase(1200, 900), 0.001f)
        for (now in 0L until 3_600L) assertTrue(kotlin.math.abs(breathPhase(now + 1, 900) - breathPhase(now, 900)) < 0.01f)
    }
}
