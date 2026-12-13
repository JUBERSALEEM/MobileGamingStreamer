package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source-tree pins for the real-time delivery and capture-ownership rules.
 * The render loop and transport are Android code the JVM cannot execute, so
 * these tests fix the wiring the pure policies depend on.
 */
class RealtimeAndCaptureOwnershipStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun theRenderLoopPacesEachOutputToItsOwnFrameRate() {
        val engine = src("capture/DualOutputEngine.kt")
        assertTrue(
            "render loop must gate each output with its phase-preserving clock",
            engine.contains(".take(nowNs, gotFrame")
        )
        assertTrue(
            "pacing must use the output's own configured rate",
            engine.contains("OutputFrameClock(pipeline.output.currentFps())")
        )
        assertTrue(
            "presentation must be tracked per output, not once for all outputs",
            engine.contains("val outputClocks = activeOutputClocks") &&
                engine.contains("outputClocks.getOrPut(pipeline.id)")
        )
    }

    @Test
    fun everyVideoFrameGoesThroughTheBacklogPolicyBeforeTheTransport() {
        val pipeline = src("capture/OutputPipeline.kt")
        assertTrue(
            "video must be gated by the per-output backlog policy",
            pipeline.contains("backlog.onVideoFrame(client.getItemsInCache(), isKeyframe)")
        )
        val sendIndex = pipeline.indexOf("client.sendVideo(buffer, info)")
        val gateIndex = pipeline.indexOf("backlog.onVideoFrame(")
        assertTrue("the backlog gate must precede client.sendVideo", gateIndex in 0 until sendIndex)
    }

    @Test
    fun theTransportQueueIsBoundedToTheBacklogWindow() {
        val pipeline = src("capture/OutputPipeline.kt")
        val transportProfile = src("capture/TransportVideoProfile.kt")
        assertTrue("active profile must supply the transport queue capacity",
            transportProfile.contains("setQueueCapacity(VideoBacklogPolicy.queueCapacityFor(fps))"))
        assertTrue("transport must use the active encoder profile",
            pipeline.contains("TransportVideoProfile(owner.activeWidth, owner.activeHeight, owner.activeFps)"))
        assertTrue("transport queue must be resized before connect", pipeline.contains("client.resizeCache(capacity)"))
        assertTrue(
            "the connect path must bound the queue before it connects",
            pipeline.indexOf("client.resizeCache(") < pipeline.indexOf("client.connect(url)")
        )
    }

    @Test
    fun aKeyframeIsRequestedWhenVideoIsWithheld() {
        val pipeline = src("capture/OutputPipeline.kt")
        assertTrue(pipeline.contains("VideoBacklogPolicy.Action.DROP_AND_REQUEST_KEYFRAME -> {"))
        assertTrue(pipeline.contains("requestKeyframe()"))
    }

    @Test
    fun aSecondVideoCaptureTestCannotStartDuringABroadcast() {
        val activity = src("MainActivity.kt")
        val guard = "if (broadcastActive || broadcastStarting) {"
        // Both entry points refuse: the START TEST request and the consent result.
        val occurrences = Regex(Regex.escape(guard)).findAll(activity).count()
        assertTrue(
            "capture test must refuse during a broadcast at both entry points, found $occurrences",
            occurrences >= 2
        )
        val testStart = activity.indexOf("val testIntent = Intent(this, ScreenCaptureService::class.java)")
        val refusalBeforeStart = activity.lastIndexOf(guard, testStart)
        assertTrue("the consent-result refusal must precede the test service start", refusalBeforeStart in 0 until testStart)
    }

    @Test
    fun liveStartupDoesNotReferenceTheDiagnosticCaptureService() {
        // The diagnostic ScreenCaptureService must not be wired into live startup.
        val service = src("capture/RtmpBroadcastService.kt")
        assertFalse(
            "live startup must not start the diagnostic capture service",
            service.contains("ScreenCaptureService")
        )
    }
}
