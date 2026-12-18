package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Dual-path I-frame interval (Directive Priority 2).
 *
 * Before this change the dual path's encoder hard-coded a 2 s interval and
 * ignored the workspace setting. The rules pinned here:
 *  - the workspace setting reaches every dual output;
 *  - each output holds its own copy, coerced to the supported 1–4 s window;
 *  - the encoder format uses that copy, never a literal.
 *
 * Whether the hardware honours the requested interval is NOT proven here. It
 * needs device evidence and is reported as DEVICE NOT VERIFIED.
 */
class IframeIntervalPerOutputTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    private fun input(id: String, iframe: Int) = DualOutputEngine.PipelineInput(
        id = id,
        label = id,
        profile = DestinationProfile(),
        url = "rtmp://example.invalid/live/$id",
        iframeSeconds = iframe
    )

    @Test
    fun eachOutputKeepsItsOwnIntervalAndOneCopyCannotOverwriteAnother() {
        val youtube = input("youtube", 1)
        val custom = input("custom", 4)
        // Changing one output's copy must not touch the other.
        val changed = youtube.copy(iframeSeconds = 3)
        assertEquals(1, youtube.iframeSeconds)
        assertEquals(4, custom.iframeSeconds)
        assertEquals(3, changed.iframeSeconds)
        // The untouched output still holds its own value after the copy changed.
        assertEquals(4, custom.iframeSeconds)
    }

    @Test
    fun aPipelineInputWithoutAnIntervalUsesTheSupportedDefault() {
        val plain = DualOutputEngine.PipelineInput(
            id = "x", label = "x", profile = DestinationProfile(), url = "rtmp://e/x"
        )
        assertEquals(EncoderConfig.DEFAULT_IFRAME_SECONDS, plain.iframeSeconds)
        assertEquals(2, plain.iframeSeconds)
    }

    @Test
    fun everySupportedWorkspaceValueRoundTripsUnchanged() {
        for (seconds in EncoderConfig.IFRAME_OPTIONS) {
            assertEquals(seconds, EncoderConfig.iframeOrDefault(seconds))
        }
    }

    @Test
    fun outOfWindowRequestsAreCoercedNotPassedThrough() {
        // The pipeline applies the same coercion, so a bad request never
        // reaches MediaCodec as a 0 or 99-second interval.
        assertEquals(2, EncoderConfig.iframeOrDefault(0))
        assertEquals(2, EncoderConfig.iframeOrDefault(-3))
        assertEquals(4, EncoderConfig.iframeOrDefault(99))
    }

    @Test
    fun theDualEncoderUsesThePipelineIntervalNotALiteral() {
        val pipeline = src("capture/OutputPipeline.kt")
        assertTrue(
            "encoder format must use the pipeline's interval",
            pipeline.contains("setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iframeSeconds)")
        )
        assertTrue(
            "the interval must be coerced to the supported window in the pipeline",
            pipeline.contains("val iframeSeconds: Int = EncoderConfig.iframeOrDefault(requestedIframeSeconds)")
        )
        assertTrue(
            "the hard-coded two-second interval must be gone from the destination encoder",
            !pipeline.contains("KEY_I_FRAME_INTERVAL, 2)")
        )
    }

    @Test
    fun theEngineHandsEachPipelineItsOwnInterval() {
        val engine = src("capture/DualOutputEngine.kt")
        assertTrue(
            "bringUp must pass the input's interval to its own pipeline",
            engine.contains("requestedIframeSeconds = input.iframeSeconds")
        )
    }

    @Test
    fun theServiceUsesTheWorkspaceIntervalForSharedAndIndependentPaths() {
        val service = src("capture/RtmpBroadcastService.kt")
        val startup = src("capture/StartupOutputPipeline.kt")
        assertTrue(
            "the shared path must resolve the workspace interval before encoder setup",
            service.contains("iframeSeconds = intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0)") &&
                service.contains("val iframeSeconds = startupConfig.iframeSeconds") &&
                startup.contains("iframeSeconds = EncoderConfig.iframeOrDefault(iframeSeconds)")
        )
        assertTrue(
            "the independent path must read the same workspace interval and pass it through its typed inputs",
            service.contains("val iframeSeconds = EncoderConfig.iframeOrDefault(intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0))") &&
                service.contains("StartupOutputInputs.independent(plan, iframeSeconds)") &&
                service.contains("iframeSeconds = output.iframeSeconds") &&
                startup.contains("val interval = EncoderConfig.iframeOrDefault(iframeSeconds)") &&
                startup.contains("IndependentOutputInput(entry.destinationId, entry.label, entry.toProfile(), entry.url, interval)")
        )
    }
}
