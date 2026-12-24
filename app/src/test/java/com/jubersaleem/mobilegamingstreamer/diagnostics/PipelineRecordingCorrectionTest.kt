package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import com.pedro.rtmp.rtmp.DeliveryStats
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 03B final diagnostics correction: per-destination honest geometry,
 * persistent failure counting, real generation checks and privacy boundaries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PipelineRecordingCorrectionTest {
    @After fun cleanup() { PipelineRecording.stop(); Probe.configure(false) }

    private fun delivery(
        generation: Long = 1L,
        lastVideoMs: Long? = 1_000L,
        lastAudioMs: Long? = 1_000L,
        audioPackets: Long = 10L,
        failure: DeliveryStats.Event? = null,
        failureMs: Long? = null
    ) = DeliveryStats.Snapshot(
        generation = generation, event = DeliveryStats.Event.PUBLISH_ACCEPTED,
        eventMs = 1_000L, videoPackets = 10L, audioPackets = audioPackets,
        videoBytes = 1_000L, audioBytes = 100L,
        lastVideoMs = lastVideoMs, lastAudioMs = lastAudioMs,
        avcConfig = true, keyframe = true, failure = failure, failureMs = failureMs
    )

    private fun destination(
        slot: Int = 1, selectedCodec: String = "avc (H.264)",
        canvasWidth: Int? = null, canvasHeight: Int? = null,
        sourceWidth: Int? = null, sourceHeight: Int? = null,
        sourceDimensionsBasis: String = "CODEC_CANVAS_ONLY",
        geometryEvidenceBasis: String? = sourceDimensionsBasis,
        verifiedCodec: String? = null,
        verifiedCodecMime: String? = null,
        observedCodecParameterSet: String? = null,
        generationMatch: String = "MATCH",
        delivery: DeliveryStats.Snapshot = delivery(),
        writeFailureCount: Int? = null, stalledMs: Long? = null,
        audioEncoderActive: Boolean? = true,
        audioEncodedState: AudioEncodedProgress.State? = AudioEncodedProgress.State.LOCAL_PROGRESS,
        audioStatus: String? = DiagnosticEvidence.AudioEncoderStatus.PACKETS_PROGRESSING.label
    ) = PipelineRecording.Destination(
        slot = slot, state = "LIVE", bitrateBps = 6_000_000L, reconnects = 0,
        selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30,
        selectedVideoKbps = 6000, selectedCodec = selectedCodec,
        codecWidth = canvasWidth, codecHeight = canvasHeight,
        canvasWidth = canvasWidth, canvasHeight = canvasHeight,
        sourceWidth = sourceWidth, sourceHeight = sourceHeight,
        sourceDimensionsBasis = sourceDimensionsBasis,
        geometryEvidenceBasis = geometryEvidenceBasis,
        verifiedCodec = verifiedCodec,
        verifiedCodecMime = verifiedCodecMime,
        observedCodecParameterSet = observedCodecParameterSet,
        scaling = if (sourceWidth != null) "FIT" else null,
        rotationDegrees = if (sourceWidth != null) 0 else null,
        cropRect = if (sourceWidth != null) "(0,0,1920,1080)" else null,
        destinationRect = if (sourceWidth != null) "(0,656,1080,608)" else null,
        delivery = delivery, generationMatch = generationMatch,
        transportGenerationMatches = generationMatch == "MATCH",
        writeFailureCount = writeFailureCount, stalledMs = stalledMs,
        audioEncoderActive = audioEncoderActive,
        audioEncodedState = audioEncodedState?.name,
        audioStateFresh = true, audioStatus = audioStatus
    )

    @Test fun classicCodecCanvasNeverPopulatesProducerSourceDimensions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(destination(
            canvasWidth = 1080, canvasHeight = 1920,
            sourceDimensionsBasis = "CODEC_CANVAS_ONLY"
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        Probe.record(Probe.Stage.ENCODED_VIDEO, ptsNs = 123_000L)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("producer source NOT AVAILABLE (basis CODEC_CANVAS_ONLY)"))
        assertTrue(report.contains("verified codec canvas 1080x1920 (basis CODEC_CANVAS_ONLY)"))
        assertTrue(report.contains("crop NOT AVAILABLE"))
        assertTrue(report.contains("scaling NOT AVAILABLE"))
        assertTrue(report.contains("rotation NOT AVAILABLE°"))
        assertTrue(report.contains("selected avc (H.264) (encoder unverified)"))
        assertFalse(report.contains("producer source 1080x1920"))
        val destinations = JSONObject(PipelineRecording.json())
            .getJSONArray("samples").getJSONObject(0).getJSONArray("destinations")
        val framing = destinations.getJSONObject(0).getJSONObject("framing")
        assertTrue(framing.isNull("sourceWidth"))
        assertTrue(framing.isNull("sourceHeight"))
        assertTrue(framing.isNull("cropRect"))
        assertTrue(framing.isNull("destinationRect"))
        assertEquals(1080, framing.getInt("canvasWidth"))
        assertEquals("CODEC_CANVAS_ONLY", framing.getString("sourceDimensionsBasis"))
    }

    @Test fun dualOutputsReportProducerGeometryVerifiedCanvasCodecAudioAndFailureCounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val primaryDelivery = delivery(lastVideoMs = 30_000L, lastAudioMs = 50_000L,
            failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 49_000L)
        val secondaryDelivery = delivery(generation = 4L, lastVideoMs = 49_000L,
            lastAudioMs = 49_000L, audioPackets = 99L)
        PipelineRecording.publish(true, listOf(
            destination(slot = 1, selectedCodec = "avc (H.264)",
                sourceWidth = 1920, sourceHeight = 1080,
                sourceDimensionsBasis = "PRODUCER_MEASURED",
                canvasWidth = 1080, canvasHeight = 1920,
                delivery = primaryDelivery, writeFailureCount = 2,
                stalledMs = DiagnosticEvidence.videoStallMs(primaryDelivery, 50_000L, 1L),
                audioStatus = DiagnosticEvidence.AudioEncoderStatus.STOPPED.label),
            destination(slot = 2, selectedCodec = "hevc (H.265)",
                sourceWidth = 1920, sourceHeight = 1080,
                sourceDimensionsBasis = "PRODUCER_MEASURED",
                canvasWidth = 1280, canvasHeight = 720,
                delivery = secondaryDelivery, writeFailureCount = 0,
                stalledMs = DiagnosticEvidence.videoStallMs(secondaryDelivery, 50_000L, 4L))
        ), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("producer source 1920x1080 (basis PRODUCER_MEASURED)"))
        assertTrue(report.contains("verified codec canvas 1080x1920 (basis PRODUCER_MEASURED)"))
        assertTrue(report.contains("slot 1:"))
        assertTrue(report.contains("slot 2:"))
        assertTrue(report.contains("write failures 2"))
        assertTrue(report.contains("write failures 0"))
        assertTrue(report.contains("time stalled 20000 ms"))
        assertTrue(report.contains("time stalled 1000 ms"))
        assertTrue(report.contains("selected avc (H.264) (encoder unverified)"))
        assertTrue(report.contains("selected hevc (H.265) (encoder unverified)"))
        assertTrue(report.contains("encoder stopped / not active"))
        assertTrue(report.contains("encoder packets progressing"))
        assertTrue(report.contains("transport generation MATCH"))
        assertTrue(report.contains("isolated destination true"))
    }

    @Test fun staleGenerationEvidenceNeverContributesToTransportOrAudioStatus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stale = delivery(generation = 1L, lastVideoMs = 1_000L,
            failure = DeliveryStats.Event.WRITE_FAILED, failureMs = 1_000L)
        PipelineRecording.publish(false, listOf(destination(
            delivery = stale, generationMatch = "MISMATCH",
            writeFailureCount = null, stalledMs = null,
            audioStatus = DiagnosticEvidence.AudioEncoderStatus.NOT_AVAILABLE.label
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("transport generation MISMATCH"))
        assertTrue(report.contains("video bytes written NOT AVAILABLE"))
        assertTrue(report.contains("confirmed video progress NOT AVAILABLE"))
        assertTrue(report.contains("write failures NOT AVAILABLE"))
        assertTrue(report.contains("time stalled NOT AVAILABLE"))
        assertTrue(report.contains("delivered bitrate NOT AVAILABLE"))
        assertTrue(report.contains("packet progress NOT AVAILABLE"))
        assertTrue(report.contains("encoding NOT AVAILABLE"))
    }

    @Test fun textReportNeverLabelsConfigurationAsMeasuredEncodedBitrate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(destination()), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("configured bitrate 6000000 bps"))
        assertTrue(report.contains("encoded bitrate NOT AVAILABLE"))
        assertFalse(report.contains("encoded bitrate 6000000 bps"))
        assertTrue(report.contains("receiver FPS NOT AVAILABLE"))
    }

    @Test fun allEightDestinationsKeepIndependentFailureCountsAndGenerationMatches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val max = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS
        assertEquals(8, max)
        val all = (1..max).map { slot ->
            destination(slot = slot, sourceDimensionsBasis = "PRODUCER_MEASURED",
                canvasWidth = 1080, canvasHeight = 1920,
                delivery = delivery(generation = slot.toLong()),
                writeFailureCount = slot,
                generationMatch = "MATCH")
        }
        PipelineRecording.publish(false, all, sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        (1..max).forEach { slot ->
            assertTrue(report.contains("Destination $slot ["))
            assertTrue(report.contains("write failures $slot"))
            assertTrue(report.contains("slot $slot:"))
        }
        val destinations = JSONObject(PipelineRecording.json())
            .getJSONArray("samples").getJSONObject(0).getJSONArray("destinations")
        assertEquals(max, destinations.length())
        (0 until max).forEach { i ->
            val d = destinations.getJSONObject(i)
            assertEquals(i + 1, d.getInt("slot"))
            assertEquals(i + 1, d.getJSONObject("recovery").getInt("writeFailureCount"))
            assertEquals("MATCH", d.getJSONObject("recovery").getString("generationMatch"))
        }
    }

    @Test fun classicReportsCurrentGenerationCodecMimeAndCanvasOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Probe.configure(false)
        val gen = Probe.newCodecGeneration()
        Probe.beginCodecGeneration(gen)
        // A stale previous-generation format/parameter-set is ignored.
        Probe.recordVideoFormat(gen - 1L, "video/avc")
        Probe.recordObservedParameterSetCodec(gen - 1L, "avc")
        Probe.recordVideoFormat(gen, "video/hevc")
        Probe.recordObservedParameterSetCodec(gen, "hevc")
        assertEquals("hevc", Probe.codecIdentityFor(gen)?.verifiedCodec)
        PipelineRecording.publish(false, listOf(destination(
            canvasWidth = 1280, canvasHeight = 720,
            selectedCodec = "avc (H.264)",
            verifiedCodec = "hevc (H.265)",
            verifiedCodecMime = "video/hevc",
            observedCodecParameterSet = "hevc",
            sourceDimensionsBasis = "CODEC_CANVAS_ONLY"
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("selected avc (H.264), verified hevc (H.265)"))
        assertTrue(report.contains("verified codec canvas 1280x720 (basis CODEC_CANVAS_ONLY)"))
        assertTrue(report.contains("producer source NOT AVAILABLE"))
        // New encoder generation clears evidence; requested codec alone is never verified.
        val next = Probe.newCodecGeneration()
        assertNull(Probe.codecIdentityFor(next))
        assertNull(Probe.codecIdentityFor(gen))
    }

    @Test fun dirtyPerDestinationEvidenceIsRejectedByAllowlistAndNeverRendered() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dirty = "rtmp://host/live/SECRETKEY?token=SECRET_TOKEN key=abc123"
        PipelineRecording.publish(false, listOf(destination(
            selectedCodec = dirty, audioStatus = dirty,
            sourceDimensionsBasis = dirty, geometryEvidenceBasis = dirty,
            generationMatch = dirty
        ).copy(audioEncodedState = dirty)), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        for (secret in listOf("SECRETKEY", "SECRET_TOKEN", "abc123", "rtmp://host")) {
            assertFalse("leaked $secret", report.contains(secret))
        }
        assertTrue(report.contains("encoder NOT AVAILABLE (NOT AVAILABLE)"))
        assertTrue(report.contains("basis NOT AVAILABLE"))
        assertTrue(report.contains("transport generation NOT AVAILABLE"))
    }
}
