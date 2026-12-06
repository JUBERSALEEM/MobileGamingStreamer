package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N2 structural pins: the dual-output engine is device-gated
 * (StreamBase/MediaCodec cannot run on the JVM), so the source-tree
 * contract pins the architecture instead — one shared encoder, two
 * fixed independent RTMP clients, primary-preserving telemetry, and
 * the service migration to the new engine.
 *
 * Part E evolution: destinations #3+ register as EXTRA outputs on the
 * same shared encoder (no second encoder, no fixed third client).
 * The fixed-client pin still counts exactly two; the registry and
 * its fan-out carry their own pins below.
 */
class MultiStreamStructureTest {
    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test fun engineSubclassesStreamBaseWithTwoClients() {
        val engine = src("capture/MultiRtmpStream.kt")
        assertTrue(
            "engine must reuse the library encoder path via StreamBase",
            engine.contains(") : StreamBase(context, videoSource, audioSource)")
        )
        assertEquals(
            "exactly two FIXED RTMP clients (primary + secondary); " +
                "further outputs register dynamically, never as fixed fields",
            2,
            "private val (primaryClient|secondaryClient) = RtmpClient\\("
                .toRegex().findAll(engine).count()
        )
        assertFalse(
            "the engine must not construct its own video encoder",
            engine.contains("VideoEncoder(")
        )
    }

    @Test fun extraOutputsRegisterOnTheSharedEncoder() {
        // Part E: outputs #3+ join the same encoder via a dynamic
        // registry (thread-safe: attach on main, fan-out on encoder
        // threads), with per-output handles and lifecycle.
        val engine = src("capture/MultiRtmpStream.kt")
        assertTrue(engine.contains("extraOutputs = CopyOnWriteArrayList<ExtraOutput>()"))
        assertTrue(engine.contains("fun addExtraOutput(checker: ConnectChecker): Int"))
        assertTrue(engine.contains("fun getExtraStreamClient(index: Int): RtmpStreamClient?"))
        assertTrue(engine.contains("fun startExtraStream(index: Int, endPoint: String)"))
        assertTrue(engine.contains("fun stopExtraStream(index: Int)"))
        assertTrue(engine.contains("client.connect(endPoint)"))
        // Fan-out covers config + frames + teardown for every extra.
        assertTrue(engine.contains("extra.setVideoCodec(codec)"))
        assertTrue(engine.contains("extra.setAudioCodec(codec)"))
        assertTrue(engine.contains("extra.setVideoInfo(sps, pps, vps)"))
        assertTrue(engine.contains("extra.sendVideo(videoBuffer, info)"))
        assertTrue(engine.contains("extra.sendAudio(audioBuffer, info)"))
        assertTrue(engine.contains("extra.disconnect()"))
    }

    @Test fun encodedPacketsFanOutToBothClients() {
        val engine = src("capture/MultiRtmpStream.kt")
        assertTrue(engine.contains("primaryClient.sendVideo(videoBuffer, info)"))
        assertTrue(engine.contains("secondaryClient.sendVideo(videoBuffer, info)"))
        assertTrue(engine.contains("primaryClient.sendAudio(audioBuffer, info)"))
        assertTrue(engine.contains("secondaryClient.sendAudio(audioBuffer, info)"))
        assertTrue(engine.contains("primaryClient.setVideoInfo(sps, pps, vps)"))
        assertTrue(engine.contains("secondaryClient.setVideoInfo(sps, pps, vps)"))
    }

    @Test fun secondaryLifecycleIsIndependent() {
        val engine = src("capture/MultiRtmpStream.kt")
        assertTrue(engine.contains("fun startSecondaryStream(endPoint: String)"))
        assertTrue(engine.contains("fun stopSecondaryStream()"))
        assertTrue(engine.contains("secondaryClient.connect(endPoint)"))
        val start = engine.substringAfter("fun startSecondaryStream(endPoint: String)").substringBefore("fun stopSecondaryStream()")
        assertTrue(start.indexOf("secondaryGate.activate()") < start.indexOf("secondaryClient.connect(endPoint)"))
        val audio = engine.substringAfter("override fun getAudioDataImp(").substringBefore("override fun onVideoInfoImp(")
        val video = engine.substringAfter("override fun getVideoDataImp(")
        assertTrue(audio.contains("if (secondaryGate.active) try"))
        assertTrue(video.contains("if (secondaryGate.active) try"))
        assertTrue(engine.substringAfter("fun stopSecondaryStream()").substringBefore("fun stopPrimaryStream()").contains("secondaryClient.disconnect()"))
        // Full stop still tears down both outputs.
        assertTrue(engine.contains("primaryClient.disconnect()"))
        assertTrue(engine.contains("secondaryClient.disconnect()"))
    }

    @Test fun dualClientPreservesPrimaryTelemetry() {
        val client = src("capture/DualRtmpStreamClient.kt")
        assertTrue(client.contains("override fun getDroppedVideoFrames(): Long = primary.getDroppedVideoFrames()"))
        assertTrue(client.contains("override fun getBytesSend(): Long = primary.getBytesSend()"))
        assertTrue(client.contains("fun reTrySecondary("))
        // Retry budgets stay identical on both outputs.
        assertTrue(client.contains("primary.setReTries(reTries)"))
        assertTrue(client.contains("secondary.setReTries(reTries)"))
    }

    @Test fun serviceRunsOnTheDualEngine() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("private var display: MultiRtmpStream? = null"))
        assertTrue(service.contains("val stream = MultiRtmpStream("))
        assertTrue(service.contains("secondaryChecker()"))
        assertFalse(
            "no GenericStream construction may remain",
            service.contains("GenericStream(")
        )
    }

    @Test fun secondaryCheckerDrivesOnlySecondarySeams() {
        // N4 supersedes the N2 "records only" contract by explicit
        // requirement: the secondary branch is live now (own
        // recovery driver + aggregate status contribution), but the
        // isolation teeth stay — it never drives PRIMARY recovery,
        // and its callbacks never compose message text:
        // non-terminal events republish the current aggregate
        // message unchanged, and only the terminal seam names the
        // failure (fail the output, never the session).
        val service = src("capture/RtmpBroadcastService.kt")
        val start = service.indexOf("private fun secondaryChecker()")
        assertTrue("secondaryChecker must exist", start >= 0)
        val end = service.indexOf("private fun handleSecondaryRecoveryEffect(", start)
        val body = service.substring(start, if (end > start) end else service.length)
        assertTrue(body.contains("DiagnosticEventId.SECONDARY_OUTPUT"))
        assertFalse(
            "secondary callbacks must never drive primary recovery",
            body.contains("callbackRouter")
        )
        val checkerEnd = service.indexOf("private fun handleSecondaryRecoveryEffect(", start)
        val checker = service.substring(start, if (checkerEnd > start) checkerEnd else end)
        assertTrue(
            "secondary callbacks republish the aggregate message unchanged",
            checker.contains("update(currentMessage)")
        )
        assertFalse(
            "secondary callbacks must never compose message text",
            checker.contains("update(\"")
        )
        assertTrue(
            "secondary terminal failures fail the output, never the session",
            service.substring(end, service.indexOf("private fun", end + 12)).contains("failSecondaryOutput(")
        )
    }

    @Test fun visualQualityWiringPresent() {
        val service = src("capture/RtmpBroadcastService.kt")
        // M2/M3 service seams (same device-gated reasoning).
        assertTrue(service.contains("ACTION_SET_VISUAL_QUALITY"))
        assertTrue(service.contains("applyVisualQuality("))
        assertTrue(service.contains("EnhancedSdrFilterRender()"))
        assertTrue(service.contains("gl.setFilter(0, filter)"))
        assertTrue(service.contains("DiagnosticEventId.VISUAL_QUALITY_FALLBACK"))
    }
}
