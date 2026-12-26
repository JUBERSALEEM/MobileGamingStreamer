package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class MultistreamCadenceTest {
    @Test fun staticTenFpsRequestsIdrByMediaTimeNotNominalFrameCount() {
        val cadence = KeyframeCadence()
        assertFalse(cadence.onFrame(0, true))
        for (pts in 100_000L until 1_000_000L step 100_000L) assertFalse(cadence.onFrame(pts, false))
        assertTrue(cadence.onFrame(1_000_000, false))
        assertFalse(cadence.onFrame(1_100_000, false))
        assertTrue(cadence.onFrame(2_000_000, false))
        assertFalse(cadence.onFrame(2_100_000, true))
        assertEquals(2_100_000L, cadence.lastGapUs)
        assertFalse(cadence.onFrame(3_000_000, false))
        assertTrue(cadence.onFrame(3_100_000, false))
    }

    @Test fun neverReceivingAnInitialKeyframeStillRequestsOne() {
        val cadence = KeyframeCadence()
        assertFalse(cadence.onFrame(50_000, false))
        assertTrue(cadence.onFrame(1_050_000, false))
    }

    @Test fun encoderCadencesAreIndependent() {
        val a = KeyframeCadence()
        val b = KeyframeCadence()
        a.onFrame(0, true); b.onFrame(0, true)
        a.onFrame(900_000, true)
        assertFalse(a.onFrame(1_000_000, false))
        assertTrue(b.onFrame(1_000_000, false))
    }

    @Test fun phaseClockDoesNotAliasHighRefreshPanelsToFortyFiveOrFortyEightFps() {
        for (hz in listOf(60, 90, 120, 144)) for (fps in listOf(30, 60)) {
            val clock = OutputFrameClock(fps)
            var count = 0
            for (i in 1..hz * 10) if (clock.take(i * 1_000_000_000L / hz, true)) count++
            assertTrue("$hz Hz -> $fps fps got $count in 10s", count in (fps * 10 - 2)..(fps * 10 + 2))
        }
    }

    @Test fun stalledClockDoesNotEmitCatchupBurst() {
        val clock = OutputFrameClock(60)
        assertTrue(clock.take(1_000_000_000, true))
        assertTrue(clock.take(10_000_000_000, true))
        repeat(100) { assertFalse(clock.take(10_000_000_001 + it, true)) }
    }

    @Test fun idleClockKeepsLowPowerRepeatFloor() {
        val clock = OutputFrameClock(60)
        var count = 0
        for (i in 1..1000) if (clock.take(i * 10_000_000L, false)) count++
        assertTrue("static count=$count", count in 99..101)
    }
}
