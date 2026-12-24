package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import com.pedro.rtmp.rtmp.DeliveryStats
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 03B diagnostics-correction follow-up: per-destination framing,
 * session-fenced measurements, real codec/audio identity and privacy boundaries.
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
        failure: DeliveryStats.Event? = null
    ) = DeliveryStats.Snapshot(
        generation = generation, event = DeliveryStats.Event.PUBLISH_ACCEPTED,
        eventMs = 1_000L, videoPackets = 10L, audioPackets = audioPackets,
        videoBytes = 1_000L, audioBytes = 100L,
        lastVideoMs = lastVideoMs, lastAudioMs = lastAudioMs,
        avcConfig = true, keyframe = true, failure = failure
    )

    @Test fun requestedProfileIsNeverPromotedToVerifiedCanvasOrCodec() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(PipelineRecording.Destination(
            slot = 1, state = "LIVE", bitrateBps = 6_000_000L, reconnects = 0,
            selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30,
            selectedVideoKbps = 6000, selectedCodec = "avc (H.264)",
            sourceWidth = 1920, sourceHeight = 1080, scaling = "FIT",
            rotationDegrees = 0, cropRect = "(0,0,1920,1080)",
            destinationRect = "(0,656,1080,608)", audioEncoderActive = true,
            audioEncodedState = AudioEncodedProgress.State.LOCAL_PROGRESS.name,
            audioStateFresh = true, delivery = delivery()
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        Probe.record(Probe.Stage.ENCODED_VIDEO, ptsNs = 123_000L)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("Video framing (top-left pixels):"))
        assertTrue(report.contains("source 1920x1080 → canvas NOT AVAILABLE"))
        assertTrue(report.contains("encoder NOT AVAILABLE"))
        assertTrue(report.contains("selected avc (H.264) (encoder unverified)"))
        assertTrue(report.contains("encoder packets progressing"))
        assertTrue(report.contains("isolated destination true"))
        assertFalse(report.contains("verified canvas 1080x1920"))
        // JSON keeps requested separate from verified.
        val destinations = JSONObject(PipelineRecording.json())
            .getJSONArray("samples").getJSONObject(0).getJSONArray("destinations")
        val framing = destinations.getJSONObject(0).getJSONObject("framing")
        assertTrue(framing.isNull("canvasWidth"))
        assertTrue(framing.isNull("canvasHeight"))
    }

    @Test fun dualOutputsReportIndependentVerifiedCanvasCodecAudioAndWriteFailures() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val primaryDelivery = delivery(lastVideoMs = 30_000L, lastAudioMs = 50_000L,
            failure = DeliveryStats.Event.WRITE_FAILED)
        val secondaryDelivery = delivery(generation = 4L, lastVideoMs = 49_000L,
            lastAudioMs = 49_000L, audioPackets = 99L)
        PipelineRecording.publish(true, listOf(
            PipelineRecording.Destination(
                slot = 1, state = "LIVE", bitrateBps = 6_000_000L, reconnects = 1,
                selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30,
                codecWidth = 1080, codecHeight = 1920, canvasWidth = 1080, canvasHeight = 1920,
                selectedCodec = "avc (H.264)", verifiedCodec = "hevc (H.265)",
                verifiedCodecMime = "video/hevc", frameSizeMismatch = false,
                sourceWidth = 1920, sourceHeight = 1080, scaling = "FIT",
                delivery = primaryDelivery, writeFailureCount = 2,
                stalledMs = DiagnosticEvidence.videoStallMs(primaryDelivery, 50_000L),
                audioEncoderActive = true, audioStatus = DiagnosticEvidence.AudioEncoderStatus.STOPPED.label
            ),
            PipelineRecording.Destination(
                slot = 2, state = "LIVE", bitrateBps = 3_000_000L, reconnects = 0,
                selectedWidth = 1280, selectedHeight = 720, selectedFps = 30,
                canvasWidth = 1280, canvasHeight = 720, selectedCodec = "hevc (H.265)",
                verifiedCodec = "hevc (H.265)", verifiedCodecMime = "video/hevc",
                sourceWidth = 1920, sourceHeight = 1080, scaling = "FIT",
                delivery = secondaryDelivery, writeFailureCount = 0,
                stalledMs = DiagnosticEvidence.videoStallMs(secondaryDelivery, 50_000L),
                audioEncoderActive = true, audioStatus = DiagnosticEvidence.AudioEncoderStatus.PACKETS_PROGRESSING.label
            )
        ), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("slot 1:"))
        assertTrue(report.contains("slot 2:"))
        assertTrue(report.contains("write failures 2"))
        assertTrue(report.contains("write failures 0"))
        assertTrue(report.contains("time stalled 20000 ms"))
        assertTrue(report.contains("time stalled 1000 ms"))
        assertTrue(report.contains("selected avc (H.264), verified hevc (H.265)"))
        assertTrue(report.contains("encoder stopped / not active"))
        assertTrue(report.contains("encoder packets progressing"))
        assertTrue(report.contains("isolated destination true"))
    }

    @Test fun textReportNeverLabelsConfigurationAsMeasuredEncodedBitrate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(PipelineRecording.Destination(
            slot = 1, state = "LIVE", bitrateBps = 6_000_000L, reconnects = 0,
            selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30,
            selectedVideoKbps = 6000, selectedCodec = "avc (H.264)", delivery = delivery()
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("configured bitrate 6000000 bps"))
        assertTrue(report.contains("encoded bitrate NOT AVAILABLE"))
        assertFalse(report.contains("encoded bitrate 6000000 bps"))
    }

    @Test fun dirtyPerDestinationEvidenceIsRejectedByAllowlistAndNeverRendered() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dirty = "rtmp://host/live/SECRETKEY?token=SECRET_TOKEN key=abc123"
        PipelineRecording.publish(false, listOf(PipelineRecording.Destination(
            slot = 1, state = "LIVE", bitrateBps = 1_000_000L, reconnects = 0,
            selectedWidth = 1080, selectedHeight = 1920, selectedCodec = dirty,
            verifiedCodec = dirty, verifiedCodecMime = dirty,
            audioStatus = dirty, audioEncodedState = dirty,
            cropRect = dirty, destinationRect = dirty, delivery = delivery()
        )), sessionEpochMs = 100L)
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        for (secret in listOf("SECRETKEY", "SECRET_TOKEN", "abc123", "rtmp://host")) {
            assertFalse("leaked $secret", report.contains(secret))
        }
        assertTrue(report.contains("codec NOT AVAILABLE (selected NOT AVAILABLE)"))
        assertTrue(report.contains("crop NOT AVAILABLE"))
        assertTrue(report.contains("encoding NOT AVAILABLE"))
    }
}
