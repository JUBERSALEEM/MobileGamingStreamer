package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Phase 03B follow-up: plain-text export uses real counters, never receiver claims or secrets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PipelineRecordingTextReportTest {
    @Before fun resetStatus() { PipelineRecording.publish(false, emptyList()) }
    @After fun cleanup() { PipelineRecording.stop(); Probe.configure(false) }

    @Test fun textReportExportsStructuredEvidenceWithExplicitUnknowns() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(true, listOf(PipelineRecording.Destination(
            slot = 1, state = "LIVE", bitrateBps = 6_000_000L, reconnects = 0,
            selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30,
            selectedVideoKbps = 6000, codecWidth = 1080, codecHeight = 1920,
            sourceWidth = 1920, sourceHeight = 1080, scaling = "FIT", rotationDegrees = 0,
            cropRect = "(0,0,1920,1080)", destinationRect = "(0,656,1080,608)",
            frameSizeMismatch = false, recoveryPhase = "LIVE",
            retryAttemptsUsed = 0, retryBudgetRemaining = 5, stalledMs = 0L
        )))
        PipelineRecording.start(context)
        Probe.record(Probe.Stage.ENCODED_VIDEO, ptsNs = 123_000L)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("Build and device:"))
        assertTrue(report.contains("Video framing (top-left pixels):"))
        assertTrue(report.contains("producer source 1920x1080 (basis NOT AVAILABLE) → verified codec canvas 1080x1920 (basis NOT AVAILABLE)"))
        assertTrue(report.contains("frame-size mismatch false"))
        assertTrue(report.contains("Transport (per destination, socket-level only):"))
        assertTrue(report.contains("receiver FPS NOT AVAILABLE"))
        assertTrue(report.contains("GPU timing NOT AVAILABLE"))
        assertTrue(report.contains("NOT receiver playback FPS"))
        assertFalse(report.contains("SECRET"))
    }

    @Test fun textReportNeverLeaksSecretsThroughStateAllowlist() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(PipelineRecording.Destination(1,
            "rtmp://host/live/SECRET_KEY?token=SECRET_TOKEN", 3_000_000L, 1)))
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val report = PipelineRecording.textReport()
        assertFalse(report.contains("SECRET_KEY"))
        assertFalse(report.contains("SECRET_TOKEN"))
        assertTrue(report.contains("unavailable"))
    }

    @Test fun textReportWorksWithoutAnyRecording() {
        val report = PipelineRecording.textReport()
        assertTrue(report.contains("MGS diagnostics"))
        assertTrue(report.contains("Destinations: none configured"))
        assertTrue(report.contains("NOT AVAILABLE"))
    }
}
