package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 03B final diagnostics correction: deterministic, pure evidence reducers. */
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
        val delivery = stats(eventMs = 1_000L, lastVideoMs = 10_000L, lastAudioMs = 25_000L)
        assertEquals(15_000L, DiagnosticEvidence.videoStallMs(delivery, 25_000L, 1L))
        val resumed = delivery.copy(lastVideoMs = 24_000L, videoPackets = 40L)
        assertEquals(1_000L, DiagnosticEvidence.videoStallMs(resumed, 25_000L, 1L))
        // A stale generation cannot contribute to stall even with fresh timestamps.
        assertNull(DiagnosticEvidence.videoStallMs(resumed, 25_000L, 2L))
    }

    @Test fun stallDistinguishesNoVideoProgressFromConfirmedStallAndIgnoresStaleGeneration() {
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = null), 30_000L, 1L))
        assertNull(DiagnosticEvidence.videoStallMs(null, 30_000L, 1L))
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, 2L))
        assertEquals(20_000L, DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, 1L))
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 99_000L), 30_000L, 1L))
        assertNull(DiagnosticEvidence.videoStallMs(stats(lastVideoMs = 10_000L), 30_000L, 1L,
            sessionMatches = false))
    }

    @Test fun persistentFailureCounterSurvivesPublishCyclesDuplicatesTwoFailuresAndSessionReset() {
        val ledger = DiagnosticEvidence.DestinationFailureLedger()
        val primary = ledger.counter(1)!!
        val first = stats(failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 2_000L, generation = 1L)
        assertEquals(1, primary.observe(first, 1L, 100L, true))
        // Duplicate observation across multiple publish cycles accumulates once.
        repeat(5) { assertEquals(1, primary.observe(first, 1L, 100L, true)) }
        assertEquals(1, primary.current(1L, 100L, true))
        // A second distinct failure milestone in the same generation counts twice.
        val second = first.copy(failureMs = 4_000L)
        assertEquals(2, primary.observe(second, 1L, 100L, true))
        assertEquals(2, primary.current(1L, 100L, true))
        // Transport-generation change resets to zero.
        val newGen = stats(failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 6_000L, generation = 2L)
        assertEquals(1, primary.observe(newGen, 2L, 100L, true))
        assertNull(primary.current(1L, 100L, true))
        // New session resets even if generation numbers happen to match.
        assertEquals(0, primary.observe(
            stats(eventMs = 8_000L, generation = 2L), 2L, 200L, true))
    }

    @Test fun failureCounterRejectsStaleGenerationsAndIsolatesSiblings() {
        val ledger = DiagnosticEvidence.DestinationFailureLedger()
        val primary = ledger.counter(1)!!
        val secondary = ledger.counter(2)!!
        val extra = ledger.counter(3)!!
        val gen2Failure = stats(failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 3_000L, generation = 2L)
        // Old-generation callback after reconnect is rejected, expected generation is 3.
        assertNull(primary.observe(gen2Failure, 3L, 100L, true))
        val gen3Failure = gen2Failure.copy(generation = 3L, failureMs = 4_000L)
        assertEquals(1, primary.observe(gen3Failure, 3L, 100L, true))
        // Secondary and extra destinations have independent counts and generations.
        assertEquals(0, secondary.observe(stats(eventMs = 4_000L, generation = 9L), 9L, 100L, true))
        assertEquals(1, secondary.observe(
            stats(failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 5_000L, generation = 9L),
            9L, 100L, true))
        assertEquals(0, extra.observe(stats(eventMs = 5_000L, generation = 4L), 4L, 100L, true))
        assertEquals(1, primary.current(3L, 100L, true))
        assertEquals(1, secondary.current(9L, 100L, true))
        assertEquals(0, extra.current(4L, 100L, true))
        // Session mismatch rejects stale previous-session callbacks.
        assertNull(primary.observe(gen3Failure, 3L, 100L, false))
        assertEquals(1, primary.current(3L, 100L, true))
        ledger.reset()
        assertNull(primary.current(3L, 100L, true))
    }

    @Test fun everySupportedDestinationSlotHasAnIndependentPersistentCounter() {
        val ledger = DiagnosticEvidence.DestinationFailureLedger()
        val max = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS
        assertEquals(8, max)
        // Invalid indices are rejected (never clamped into another destination).
        assertNull(ledger.counter(0))
        assertNull(ledger.counter(-1))
        assertNull(ledger.counter(max + 1))
        assertNull(ledger.counter(Int.MAX_VALUE))
        // Exercise all 8 slots: each gets distinct generations, failure counts,
        // duplicate timestamps, session epochs and stale-callback rejections.
        (1..max).forEach { slot ->
            val counter = ledger.counter(slot)!!
            val gen = 10L + slot
            val failure = stats(failure = DeliveryStats.Event.WRITE_FAILED,
                failureMs = 1_000L + slot, generation = gen)
            assertEquals(1, counter.observe(failure, gen, 500L, true))
            repeat(3) { assertEquals(1, counter.observe(failure, gen, 500L, true)) }
            assertEquals(2, counter.observe(
                failure.copy(failureMs = 2_000L + slot), gen, 500L, true))
            assertEquals(3, counter.observe(
                failure.copy(failureMs = 3_000L + slot), gen, 500L, true))
            // Stale previous-generation callback rejected.
            assertNull(counter.observe(failure.copy(generation = gen - 1L), gen, 500L, true))
            assertEquals(3, counter.current(gen, 500L, true))
        }
        // Verify no cross-slot contamination after every slot has been populated.
        (1..max).forEach { slot ->
            val gen = 10L + slot
            assertEquals(3, ledger.counter(slot)!!.current(gen, 500L, true))
            (1..max).filter { it != slot }.forEach { other ->
                assertNull(ledger.counter(other)!!.current(gen, 500L, true))
            }
        }
        // New session resets every slot, and counters persist across repeated publishes.
        (1..max).forEach { slot ->
            val gen = 10L + slot
            val counter = ledger.counter(slot)!!
            assertEquals(0, counter.observe(stats(eventMs = 3_000L + slot, generation = gen),
                gen, 600L, true))
            assertEquals(0, counter.current(gen, 600L, true))
            assertNull(counter.current(gen, 500L, true))
        }
    }

    @Test fun transportGenerationMatchIsIndependentOfSessionAndNeverDefaultsToTrue() {
        assertEquals(DiagnosticEvidence.GenerationMatch.MATCH,
            DiagnosticEvidence.generationMatch(stats(generation = 5L), 5L))
        assertEquals(DiagnosticEvidence.GenerationMatch.MISMATCH,
            DiagnosticEvidence.generationMatch(stats(generation = 4L), 5L))
        assertEquals(DiagnosticEvidence.GenerationMatch.UNKNOWN,
            DiagnosticEvidence.generationMatch(stats(generation = 5L), null))
        assertEquals(DiagnosticEvidence.GenerationMatch.UNKNOWN,
            DiagnosticEvidence.generationMatch(null, 5L))
    }

    @Test fun codecIdentityIsNeverInferredFromRequestedProfileAlone() {
        assertEquals("avc (H.264)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.AVC, DiagnosticEvidence.VideoCodecIdentity.AVC))
        assertEquals("selected avc (H.264), verified hevc (H.265)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.AVC, DiagnosticEvidence.VideoCodecIdentity.HEVC))
        assertEquals("selected hevc (H.265) (encoder unverified)", DiagnosticEvidence.describeCodec(
            DiagnosticEvidence.VideoCodecIdentity.HEVC, null))
        assertEquals(DiagnosticsReport.NOT_AVAILABLE, DiagnosticEvidence.describeCodec(null, null))
        val requestedOnly = DiagnosticEvidence.codecEvidence("hevc")
        assertNull(requestedOnly.verified)
        val hevc = DiagnosticEvidence.codecEvidence("hevc", verifiedMime = "video/hevc",
            observedParameterSet = "hevc")
        assertEquals(DiagnosticEvidence.VideoCodecIdentity.HEVC, hevc.verified)
        val avc = DiagnosticEvidence.codecEvidence("avc", verifiedMime = "video/avc",
            observedParameterSet = "avc")
        assertEquals(DiagnosticEvidence.VideoCodecIdentity.AVC, avc.verified)
    }

    @Test fun probeCodecEvidenceIsSessionAndGenerationBound() {
        Probe.configure(false) // clears identity
        val first = Probe.newCodecGeneration()
        val second = Probe.newCodecGeneration()
        val third = Probe.newCodecGeneration()
        assertNull(Probe.codecIdentityFor(first))
        Probe.beginCodecGeneration(first)
        Probe.recordVideoFormat(first, "video/avc", 1920, 1080)
        Probe.recordObservedParameterSetCodec(first, "avc")
        assertEquals("avc", Probe.codecIdentityFor(first)?.verifiedCodec)
        assertEquals("video/avc", Probe.codecIdentityFor(first)?.formatMime)
        // Late callback from an old generation is rejected.
        Probe.recordObservedParameterSetCodec(0L, "hevc")
        assertEquals("avc", Probe.codecIdentityFor(first)?.verifiedCodec)
        // New encoder generation clears old evidence.
        Probe.beginCodecGeneration(second)
        assertNull(Probe.codecIdentityFor(first))
        assertNull(Probe.codecIdentityFor(second)?.verifiedCodec)
        Probe.recordObservedParameterSetCodec(second, "hevc")
        assertEquals("hevc", Probe.codecIdentityFor(second)?.verifiedCodec)
        // Old-generation callback cannot overwrite current evidence.
        Probe.recordObservedParameterSetCodec(first, "avc")
        Probe.recordVideoFormat(first, "video/avc")
        assertEquals("hevc", Probe.codecIdentityFor(second)?.verifiedCodec)
        assertNull(Probe.codecIdentityFor(second)?.formatMime)
        // New session clears previous MIME and parameter-set evidence.
        Probe.configure(false)
        Probe.clearCodecIdentity()
        assertNull(Probe.codecIdentityFor(second))
        Probe.beginCodecGeneration(third)
        Probe.recordVideoFormat(third, "video/hevc")
        assertEquals("hevc", Probe.codecIdentityFor(third)?.verifiedCodec)
        Probe.clearCodecIdentity()
        assertNull(Probe.codecIdentityFor(third))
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
            DiagnosticEvidence.EncodedBitrateSample(2_000L, 7_000L, 4_000_000.0, 2_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(8_000L, 14_000L, 5_800_000.0, 8_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, -1.0, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 0.0, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, Double.NaN, 9_000L, 2L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 9_000_000.0, 9_000L, 2L, 2L,
                sessionMatches = false),
            DiagnosticEvidence.EncodedBitrateSample(9_000L, 15_000L, 9_000_000.0, 9_000L, 1L, 2L),
            DiagnosticEvidence.EncodedBitrateSample(20_000L, 25_000L, 9_000_000.0, 20_000L, 2L, 2L)
        )
        assertEquals(5_800_000L, DiagnosticEvidence.latestEncodedBitrateBps(samples, 20_000L, true))
        assertNull(DiagnosticEvidence.latestEncodedBitrateBps(samples, 45_000L, true))
        assertNull(DiagnosticEvidence.latestEncodedBitrateBps(samples, 20_000L, false))
        assertTrue(samples.isNotEmpty())
    }
}
