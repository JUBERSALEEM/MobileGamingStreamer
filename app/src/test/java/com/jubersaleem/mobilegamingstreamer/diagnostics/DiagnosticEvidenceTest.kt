package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress
import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 03B diagnostics-correction follow-up: deterministic, pure evidence reducers. */
class DiagnosticEvidenceTest {
    private fun stats(
        eventMs: Long = 1_000L,
        lastVideoMs: Long? = 1_000L,
        lastAudioMs: Long? = 1_000L,
        failure: DeliveryStats.Event? = null,
        failureMs: Long? = null,
        generation: Long = 1L
    ) = DeliveryStats.Snapshot(
        generation = generation, event = DeliveryStats.Event.PUBLISH_ACCEPTED,
        eventMs = eventMs, videoPackets = 20L, audioPackets = 20L,
        videoBytes = 2000L, audioBytes = 200L,
        lastVideoMs = lastVideoMs, lastAudioMs = lastAudioMs,
        avcConfig = true, keyframe = true, failure = failure, failureMs = failureMs
    )

    @Test fun stallUsesLatestConfirmedVideoProgressNotAudioProgress() {
        // Audio keeps writing at t=25_000, video stopped at t=10_000.
        val delivery = stats(eventMs = 1_000L, lastVideoMs = 10_000L, lastAudioMs = 25_000L)
        assertEquals(15_000L, DiagnosticEvidence.videoStallMs(delivery, 25_000L))

        // Video resumes: stall resets to the new confirmed socket write.
        val resumed = delivery.copy(lastVideoMs = 24_000L, videoPackets = 40L)
        assertEquals(1_000L, DiagnosticEvidence.videoStallMs(resumed, 25_000L))
    }

    @Test fun stallDistinguishesNoVideoProgressFromConfirmedStallAndIgnoresStaleGeneration() {
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = null), 30_000L))
        assertNull(DiagnosticEvidence.videoStallMs(null, 30_000L))
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, 2L))
        assertEquals(20_000L, DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, 1L))
        // Future timestamps and session mismatch are never a confirmed stall.
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 99_000L), 30_000L))
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, sessionMatches = false))
    }

    @Test fun writeFailureCountsMultipleFailuresRecoverySessionResetAndIndependentDestinations() {
        val primary = DiagnosticEvidence.WriteFailureCounter()
        val secondary = DiagnosticEvidence.WriteFailureCounter()
        assertEquals(0, primary.observe(DeliveryStats.Event.PUBLISH_ACCEPTED, 1_000L, 1L, true))
        assertEquals(1, primary.observe(DeliveryStats.Event.WRITE_FAILED, 2_000L, 1L, true))
        // Same timestamp duplicate or a later non-failure does not add or erase.
        assertEquals(1, primary.observe(DeliveryStats.Event.WRITE_FAILED, 2_000L, 1L, true))
        assertEquals(1, primary.observe(DeliveryStats.Event.PUBLISH_ACCEPTED, 3_000L, 1L, true))
        assertEquals(2, primary.observe(DeliveryStats.Event.WRITE_FAILED, 4_000L, 1L, true))
        assertEquals(2, primary.current(1L, true))
        assertNull(primary.current(2L, true))
        assertNull(primary.current(1L, false))
        // Independent destination and a new session boundary.
        assertEquals(0, secondary.observe(DeliveryStats.Event.WRITE_FAILED, 5_000L, 7L, true))
        assertEquals(1, secondary.observe(DeliveryStats.Event.WRITE_FAILED, 6_000L, 7L, true))
        primary.reset()
        assertEquals(0, primary.observe(DeliveryStats.Event.WRITE_FAILED, 7_000L, 9L, true))
        assertEquals(1, secondary.current(7L, true))
    }

    @Test fun codecIdentityIsNeverInferredFromMissingOrDefaultEvidence() {
        assertEquals("avc (H.264)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.AVC, DiagnosticEvidence.VideoCodecIdentity.AVC))
        assertEquals("selected avc (H.264), verified hevc (H.265)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.AVC, DiagnosticEvidence.VideoCodecIdentity.HEVC))
        assertEquals("selected hevc (H.265) (encoder unverified)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.HEVC, null))
        assertEquals(DiagnosticsReport.NOT_AVAILABLE, DiagnosticEvidence.describeCodec(null, null))
        val hevc = DiagnosticEvidence.codecEvidence("hevc", verifiedMime = "video/hevc",
            verifiedCodecName = "c2.qti.hevc.encoder", observedParameterSet = "hevc")
        assertEquals(DiagnosticEvidence.VideoCodecIdentity.HEVC, hevc.verified)
        val avc = DiagnosticEvidence.codecEvidence(null, observedParameterSet = "avc")
        assertEquals(DiagnosticEvidence.VideoCodecIdentity.AVC, avc.verified)
    }

    @Test fun audioStatusSeparatesLifecycleFromProjectionAndPacketProgress() {
        assertEquals(DiagnosticEvidence.AudioEncoderStatus.STOPPED.label,
            DiagnosticEvidence.audioStatus(DiagnosticEvidence.AudioLifecycle(
                encoderActive = false, packetProgress = AudioEncodedProgress.State.LOCAL_PROGRESS,
                audioPackets = 100L, stateFresh = true)).label)
        assertEquals(DiagnosticEvidence.AudioEncoderStatus.PACKETS_PROGRESSING.label,
            DiagnosticEvidence.audioStatus(DiagnosticEvidence.AudioLifecycle(
                encoderActive = true, packetProgress = AudioEncodedProgress.State.LOCAL_PROGRESS,
                stateFresh = true)).label)
        assertEquals(DiagnosticEvidence.AudioEncoderStatus.ACTIVE_CONFIRMED.label,
            DiagnosticEvidence.audioStatus(DiagnosticEvidence.AudioLifecycle(
                encoderActive = true, packetProgress = AudioEncodedProgress.State.OBSERVING,
                audioPackets = 0L, stateFresh = true)).label)
        assertEquals(DiagnosticEvidence.AudioEncoderStatus.INITIALIZED_NO_PROGRESS.label,
            DiagnosticEvidence.audioStatus(DiagnosticEvidence.AudioLifecycle(
                encoderActive = true, packetProgress = AudioEncodedProgress.State.UNKNOWN,
                audioPackets = 0L, stateFresh = false)).label)
        assertEquals(DiagnosticEvidence.AudioEncoderStatus.NOT_AVAILABLE.label,
            DiagnosticEvidence.audioStatus(DiagnosticEvidence.AudioLifecycle()).label)
        assertFalse(DiagnosticEvidence.AudioEncoderStatus.NOT_AVAILABLE.label.contains("active"))
    }

    @Test fun encodedBitrateSelectsLatestValidMeasurementAndRejectsCommandsOrStaleSessions() {
        val samples = listOf(
            DiagnosticEvidence.EncodedBitrateSample(1_000L, 6_000L, 5_000_000.0, 1_000L, 2L, 2L),
            // Out-of-order older window must not win.
            DiagnosticEvidence.EncodedBitrateSample(2_000L, 7_000L, 4_000_000.0, 2_000L, 2L, 2L),
            // Newest valid window.
            DiagnosticEvidence.EncodedBitrateSample(8_000L, 14_000L, 5_800_000.0, 8_000L, 2L, 2L),
            // Invalid values / stale session / stale encoder generation / future window.
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, -1.0, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 0.0, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, Double.NaN, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 9_000_000.0, 9_000L, 2L, 2L,
                sessionMatches = false),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 9_000_000.0, 9_000L, 1L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(20_000L, 25_000L, 9_000_000.0, 20_000L, 2L, 2L)
        )
        assertEquals(5_800_000L, DiagnosticEvidence.latestEncodedBitrateBps(samples, 20_000L, true))
        // Freshness: after 15 s without a new window, evidence is NOT AVAILABLE.
        assertNull(DiagnosticEvidence.latestEncodedBitrateBps(samples, 40_000L, true))
        assertNull(DiagnosticEvidence.latestEncodedBitrateBps(samples, 20_000L, false))
        assertTrue(samples.isNotEmpty())
    }
}
