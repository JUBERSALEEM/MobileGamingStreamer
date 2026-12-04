package com.arcstream.studio.engine

import org.junit.Assert.*
import org.junit.Test

class VideoDecodePacingTest {
    @Test fun ptsNotDecodeDurationDrivesPlayback() {
        assertEquals(1_033_333_000L, VideoDecodePacing.targetNs(1_000_000_000L, 0, 1_033_333, 1_000_000))
    }
    @Test fun loopContinuationDoesNotResetToAWallClockDelay() {
        var offset = 0L
        repeat(1000) { offset = VideoDecodePacing.nextLoopOffsetUs(offset, 1_000_000, 983_333, 16_667) }
        assertEquals(1_000_000_000L, offset)
    }
    @Test fun unknownDurationUsesFinalPtsAndFrameDuration() {
        assertEquals(1_000_000L, VideoDecodePacing.nextLoopOffsetUs(0, 0, 983_333, 16_667))
    }
    @Test fun earlyFramesWaitAndDecodeJitterDoesNotCut60fpsTo30() {
        val target = 1_016_666_000L
        assertFalse(VideoDecodePacing.publish(target - 1, target, 1_000_000_000L))
        assertTrue(VideoDecodePacing.publish(target + 500_000L, target, 1_000_000_000L))
    }
    @Test fun higherRateSourcesAreCappedByPresentationTimeline() {
        assertFalse(VideoDecodePacing.publish(1_020_000_000L, 1_008_333_000L, 1_000_000_000L))
        assertFalse(VideoDecodePacing.publish(1_020_000_000L, 1_013_888_000L, 1_000_000_000L))
    }
}
