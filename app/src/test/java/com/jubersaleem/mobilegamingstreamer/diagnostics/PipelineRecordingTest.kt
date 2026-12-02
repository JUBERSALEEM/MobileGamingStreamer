package com.jubersaleem.mobilegamingstreamer.diagnostics

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PipelineRecordingTest {
    @After fun cleanup() { PipelineRecording.stop(); Probe.configure(false) }

    @Test fun reportIsStructuredAndInvalidStateCannotExportSecrets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.publish(false, listOf(PipelineRecording.Destination(1,
            "rtmp://host/live/SECRET_KEY?token=SECRET_TOKEN", 3000000L, 2)))
        PipelineRecording.start(context)
        Probe.record(Probe.Stage.ENCODED_VIDEO, ptsNs = 123000)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        val text = PipelineRecording.json()
        assertFalse(text.contains("SECRET_KEY"))
        assertFalse(text.contains("SECRET_TOKEN"))
        val root = JSONObject(text)
        val sample = root.getJSONArray("samples").getJSONObject(0)
        assertTrue(sample.isNull("receiverPlaybackFps"))
        assertTrue(sample.isNull("wireTransmissionFps"))
        assertEquals("unavailable", sample.getJSONArray("destinations").getJSONObject(0).getString("state"))
        assertEquals("ENCODED_VIDEO", sample.getJSONArray("stages").getJSONObject(0).getString("stage"))
        assertFalse(Probe.enabled)
    }

    @Test fun recordingIsBoundedAndStartIsIdempotent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.start(context)
        assertEquals(1, PipelineRecording.state.value.samples)
        repeat(200) { PipelineRecording.sampleNow() }
        val root = JSONObject(PipelineRecording.json())
        assertEquals(120, root.getJSONArray("samples").length())
        assertFalse(PipelineRecording.state.value.recording)
        assertEquals("time_limit", root.getJSONObject("header").getString("stopReason"))
        assertFalse(Probe.enabled)
    }

    @Test fun aNewRecordingClearsOldDataAndStopDoesNotAddInventedSamples() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PipelineRecording.start(context)
        PipelineRecording.sampleNow()
        PipelineRecording.stop()
        PipelineRecording.start(context)
        PipelineRecording.stop()
        assertEquals(0, JSONObject(PipelineRecording.json()).getJSONArray("samples").length())
    }
}
