package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-output presentation rate. Each output must be encoded at its own frame
 * rate, whatever rate the capture surface delivers.
 */
class OutputFramePacingTest {

    private val second = 1_000_000_000L

    /** Feed frames at [sourceHz] for one second; return presentation times. */
    private fun presentedOverOneSecond(sourceHz: Int, fps: Int): List<Long> {
        val period = OutputFramePacing.periodNsFor(fps)
        val step = second / sourceHz
        var last = 0L
        val presented = mutableListOf<Long>()
        var now = step
        while (now <= second) {
            if (OutputFramePacing.isPresentDue(now, last, period, hasNewFrame = true)) {
                last = now
                presented += now
            }
            now += step
        }
        return presented
    }

    @Test
    fun a120HzSurfaceFeedsA60FpsOutputAtRoughly60FramesPerSecond() {
        val presented = presentedOverOneSecond(sourceHz = 120, fps = 60)
        assertTrue("expected about 60 presentations, got ${presented.size}", presented.size in 58..62)
    }

    @Test
    fun a60HzSurfaceFeedsA60FpsOutputWithoutLosingFrames() {
        val presented = presentedOverOneSecond(sourceHz = 60, fps = 60)
        assertTrue("expected about 60 presentations, got ${presented.size}", presented.size >= 58)
    }

    @Test
    fun a120HzSurfaceFeedsA30FpsOutputAtRoughly30FramesPerSecond() {
        val presented = presentedOverOneSecond(sourceHz = 120, fps = 30)
        assertTrue("expected about 30 presentations, got ${presented.size}", presented.size in 28..32)
    }

    @Test
    fun consecutivePresentationsNeverCloserThanTheMinimumGap() {
        val period = OutputFramePacing.periodNsFor(60)
        val gap = OutputFramePacing.minGapNs(period)
        val presented = presentedOverOneSecond(sourceHz = 120, fps = 60)
        presented.zipWithNext().forEach { (a, b) ->
            assertTrue("gap ${b - a} is below ${gap}", b - a >= gap)
        }
    }

    @Test
    fun jitterOfAFewMillisecondsDoesNotHalveA60FpsOutput() {
        // A frame arriving 1 ms early must still be presented.
        val period = OutputFramePacing.periodNsFor(60)
        val last = 100_000_000L
        assertTrue(
            OutputFramePacing.isPresentDue(
                nowNs = last + period - 1_000_000L,
                lastPresentNs = last,
                periodNs = period,
                hasNewFrame = true
            )
        )
    }

    @Test
    fun aFrameWithinTheMinimumGapIsSkippedForThatOutput() {
        val period = OutputFramePacing.periodNsFor(60)
        val last = 100_000_000L
        assertFalse(
            OutputFramePacing.isPresentDue(
                nowNs = last + 2_000_000L,
                lastPresentNs = last,
                periodNs = period,
                hasNewFrame = true
            )
        )
    }

    @Test
    fun aStaticScreenStillFeedsTheEncoderAtTheRepeatFloor() {
        val period = OutputFramePacing.periodNsFor(60)
        var last = 0L
        var presented = 0
        var now = FramePacing.REPEAT_INTERVAL_NS
        while (now <= 10 * second) {
            if (OutputFramePacing.isPresentDue(now, last, period, hasNewFrame = false)) {
                last = now
                presented++
            }
            now += 10_000_000L
        }
        assertTrue("expected at least 9 presentations per second, got $presented", presented >= 90)
    }

    @Test
    fun theFirstPresentationIsAlwaysDue() {
        assertTrue(OutputFramePacing.isPresentDue(1L, 0L, OutputFramePacing.periodNsFor(60), hasNewFrame = true))
    }

    @Test
    fun periodMatchesTheConfiguredFrameRate() {
        assertEquals(16_666_666L, OutputFramePacing.periodNsFor(60))
        assertEquals(33_333_333L, OutputFramePacing.periodNsFor(30))
    }

    @Test
    fun aNonPositiveRateCannotDivideByZero() {
        assertEquals(second, OutputFramePacing.periodNsFor(0))
    }
}
