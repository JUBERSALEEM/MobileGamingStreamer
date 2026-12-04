package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPlaybackClockTest {
    @Test
    fun `looping playback wraps to beginning from monotonic elapsed time`() {
        assertEquals(0L, VideoPlaybackClock.positionMs(0L, 1_000L, loop = true))
        assertEquals(250L, VideoPlaybackClock.positionMs(2_250L, 1_000L, loop = true))
        assertFalse(VideoPlaybackClock.ended(2_250L, 1_000L, loop = true))
    }

    @Test
    fun `one shot playback holds the duration and reports ended`() {
        assertEquals(900L, VideoPlaybackClock.positionMs(900L, 1_000L, loop = false))
        assertEquals(1_000L, VideoPlaybackClock.positionMs(2_000L, 1_000L, loop = false))
        assertTrue(VideoPlaybackClock.ended(1_000L, 1_000L, loop = false))
        assertFalse(VideoPlaybackClock.ended(999L, 1_000L, loop = false))
    }

    @Test
    fun `invalid durations and negative elapsed time are bounded`() {
        assertEquals(0L, VideoPlaybackClock.positionMs(-20L, 0L, loop = true))
        assertEquals(0L, VideoPlaybackClock.positionMs(-20L, 1_000L, loop = false))
        assertFalse(VideoPlaybackClock.ended(10_000L, 0L, loop = false))
    }
}
