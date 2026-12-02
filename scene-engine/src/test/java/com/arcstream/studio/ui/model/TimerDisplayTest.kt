package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerDisplayTest {
    @Test
    fun formatsElapsedTimerAcrossMinuteAndHourBoundaries() {
        assertEquals("00:01:05", timerDisplayText(1_000L, 66_000L))
        assertEquals("01:00:00", timerDisplayText(1_000L, 3_601_000L))
    }

    @Test
    fun futureStartDoesNotProduceNegativeTime() {
        assertEquals("00:00:00", timerDisplayText(20_000L, 10_000L))
    }
}
