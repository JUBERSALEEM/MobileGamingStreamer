package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Dual-output reconnect wiring (structural).
 *
 * The reconnect glue runs only on a device (the JVM harness excludes the
 * Android layer), so these pins hold the contract in place: a socket-only
 * retry on ONE output, gated by the pure policy, scheduled only after
 * startup, and cancelled with the session. The pure rules themselves are
 * pinned by [DualReconnectPolicyTest] and [SessionLifecycleTest].
 */
class DualReconnectWiringTest {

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
    fun thePipelineRetryIsSocketOnlyAndCannotTouchTheEncoder() {
        val pipeline = src("capture/OutputPipeline.kt")
        assertTrue(
            "retry mirrors the library's own reTry: budget check, then reConnect",
            pipeline.contains("client.shouldRetry(reason)") &&
                pipeline.contains("client.reConnect(delayMs)")
        )
        assertTrue(
            "a reconnected transport must re-earn LIVE (mediaReported resets)",
            pipeline.contains("mediaReported = false")
        )
        assertTrue(
            "the library budget matches the policy's per-episode bound",
            pipeline.contains("client.setReTries(DualReconnectPolicy.MAX_ATTEMPTS)")
        )
        val retryIndex = pipeline.indexOf("fun retryTransport")
        assertTrue("retryTransport exists", retryIndex >= 0)
        // The body ends where the next member of ANY visibility begins.
        val nextMember = listOf(
            pipeline.indexOf("\n    fun ", retryIndex),
            pipeline.indexOf("\n    private fun ", retryIndex),
            pipeline.indexOf("\n    val ", retryIndex)
        ).filter { it > retryIndex }.min()
        assertTrue("a member follows retryTransport", nextMember != null)
        // The encoder objects must stay out of the retry body.
        val retryBody = pipeline.substring(retryIndex, nextMember)
        assertFalse("retry must not create or release a codec", retryBody.contains("MediaCodec"))
        assertFalse("retry must not disconnect the client", retryBody.contains("client.disconnect()"))
    }

    @Test
    fun theEngineRetryIsGatedByPolicyAndCountsEpisodes() {
        val engine = src("capture/DualOutputEngine.kt")
        assertTrue(
            "only a FAILED output may retry",
            engine.contains("if (lifecycle.state != PipelineState.FAILED) return false")
        )
        assertTrue(
            "the policy decides retryability",
            engine.contains("DualReconnectPolicy.isRetryable(reason, reasonText)")
        )
        assertTrue(
            "the budget is the episode count",
            engine.contains("DualReconnectPolicy.canRetry(used)")
        )
        assertTrue(
            "the backoff delay reaches the library reconnect",
            engine.contains("DualReconnectPolicy.retryDelayMs(attempt)")
        )
        assertTrue(
            "a successful connect ends the episode (budget resets)",
            engine.contains("episodeAttempts[id] = 0")
        )
    }

    @Test
    fun theServiceSchedulesTheRetryOnlyAfterStartup() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The retry is scheduled in the post-startup branch of onPipelineFailed:
        // the startup rollback branch returns before scheduleDualRetry runs.
        val failureHandler = service.substring(
            service.indexOf("override fun onPipelineFailed"),
            service.indexOf("override fun onRenderFps")
        )
        assertTrue(
            "startup rollback stays before any retry",
            failureHandler.indexOf("did not start") < failureHandler.indexOf("scheduleDualRetry")
        )
        assertTrue(
            "a stopped session never schedules a retry",
            failureHandler.contains("!stopping")
        )
        assertTrue(
            "an exhausted budget is recorded, never retried",
            service.contains("engine.reconnectsExhausted(id)")
        )
    }

    @Test
    fun aReconnectedOutputMustDeliverAKeyframeBeforeVideoResumes() {
        val engine = src("capture/DualOutputEngine.kt")
        val success = engine.substring(
            engine.indexOf("override fun onConnectionSuccess()"),
            engine.indexOf("override fun onConnectionFailed(")
        )
        assertTrue(
            "reconnect requests a keyframe (the transport joined mid-GOP)",
            success.contains("requestKeyframe()")
        )
    }

    @Test
    fun aReconnectedTransportReceivesTheSequenceHeadersAgain() {
        val engine = src("capture/DualOutputEngine.kt")
        val success = engine.substring(
            engine.indexOf("override fun onConnectionSuccess()"),
            engine.indexOf("override fun onConnectionFailed(")
        )
        assertTrue(
            "reconnect re-declares the cached SPS/PPS (a new socket has none)",
            success.contains("resendVideoInfo()")
        )
        val pipeline = src("capture/OutputPipeline.kt")
        assertTrue(
            "SPS/PPS are cached when the encoder produces them",
            pipeline.contains("cachedSps = sps") && pipeline.contains("cachedPps = pps")
        )
        assertTrue(
            "resendVideoInfo re-sends the cached headers",
            pipeline.contains("fun resendVideoInfo()") &&
                pipeline.contains("client.setVideoInfo(sps, pps, null)")
        )
    }

    @Test
    fun theDualPathRunsTheDirectControlPlane() {
        // The stats/lifecycle worker publishes WATCHING, VIEWS and the
        // confirmed live start (TIME). It existed only on the shared path,
        // so a dual session showed "—" for all three forever.
        val service = src("capture/RtmpBroadcastService.kt")
        val dualStart = service.indexOf("private fun startDualIfPlanned(")
        val afterDeadline = service.indexOf(
            "handler.postDelayed(dualStartupDeadline, STARTUP_TIMEOUT_MS)", dualStart
        )
        assertTrue("the dual start block posts its deadline", afterDeadline > dualStart)
        val tail = service.substring(afterDeadline, afterDeadline + 600)
        assertTrue(
            "the dual start starts the Direct control plane (stats + lifecycle)",
            tail.contains("startDirectControlPlane()")
        )
    }
}
