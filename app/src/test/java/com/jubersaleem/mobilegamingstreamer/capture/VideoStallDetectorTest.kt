package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Deterministic tests for the exact production video-specific stall rule. */
class VideoStallDetectorTest {
    @Test fun audioOnlyTrafficCannotMaskVideoOnlyStall() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        detector.observe(1L, 100L, 100L, 0L)
        var verdict = detector.observe(1L, 100L, 101L, 5_000L)
        assertFalse(verdict.videoStalled)
        assertFalse(verdict.audioStalled)
        // Audio keeps advancing for 60 seconds; video stamp stays frozen.
        for (tick in 1..12) {
            verdict = detector.observe(1L, 100L, 101L + tick.toLong(), tick * 5_000L)
        }
        assertTrue(verdict.videoStalled)
        assertFalse(verdict.audioStalled)
        assertEquals(VideoStallDetector.Kind.VIDEO_ONLY_STALL, verdict.kind)
    }

    @Test fun videoOnlyTrafficWithFrozenAudioIsAudioOnlyStall() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        detector.observe(1L, 100L, 100L, 0L)
        var verdict = detector.observe(1L, 100L, 100L, 5_000L)
        for (tick in 1..12) {
            verdict = detector.observe(1L, 100L + tick.toLong(), 100L, tick * 5_000L)
        }
        assertFalse(verdict.videoStalled)
        assertTrue(verdict.audioStalled)
        assertEquals(VideoStallDetector.Kind.AUDIO_ONLY_STALL, verdict.kind)
    }

    @Test fun bothMediaSilentBecomesFullStallAfterWindow() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        detector.observe(1L, 100L, 100L, 0L)
        assertFalse(detector.observe(1L, 100L, 100L, 19_999L).anyStalled())
        val verdict = detector.observe(1L, 100L, 100L, 20_000L)
        assertTrue(verdict.videoStalled)
        assertTrue(verdict.audioStalled)
        assertEquals(VideoStallDetector.Kind.FULL_STALL, verdict.kind)
    }

    @Test fun finiteStartupGraceBoundsMissingFirstVideo() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        assertEquals(VideoStallDetector.Kind.UNKNOWN, detector.observe(1L, null, null, 0L).kind)
        assertFalse(detector.observe(1L, null, null, 19_999L).anyStalled())
        assertTrue(detector.observe(1L, null, null, 20_000L).videoStalled)
    }

    @Test fun generationChangeRebaselinesAndStaleSnapshotIsRejected() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        detector.observe(1L, 100L, 100L, 0L)
        detector.observe(1L, 200L, 200L, 5_000L)
        val fresh = detector.observe(2L, null, null, 100_000L)
        assertEquals(VideoStallDetector.Kind.UNKNOWN, fresh.kind)
        assertFalse(fresh.videoStalled)
        // A stale snapshot on the old generation with an older clock cannot alter the new baseline.
        val stale = detector.observe(2L, 999L, 999L, 90_000L)
        assertEquals(VideoStallDetector.Kind.UNKNOWN, stale.kind)
        assertFalse(stale.videoFresh)
        assertFalse(detector.observe(2L, 300L, 300L, 105_000L).videoStalled)
    }

    @Test fun freshVideoStampClearsStallImmediately() {
        val detector = VideoStallDetector(stallMs = 20_000L, startupGraceMs = 15_000L)
        detector.observe(1L, 100L, 100L, 0L)
        assertTrue(detector.observe(1L, 100L, 100L, 25_000L).videoStalled)
        val recovered = detector.observe(1L, 200L, 100L, 30_000L)
        assertFalse(recovered.videoStalled)
        assertTrue(recovered.videoFresh)
        assertEquals(VideoStallDetector.Kind.AUDIO_ONLY_STALL, recovered.kind)
    }
}
