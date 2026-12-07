package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.library.view.GlTimestamp
import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedVideoFrameLineageTest {

    @Test
    fun normalFrameProgressionAndRealGlTimestampRewritingAndCodecRebase() {
        var nowMs = 1_000L
        val lineage = SharedVideoFrameLineage(sessionId = 77L, socketClockMs = { nowMs })
        val glTimestamp = GlTimestamp().apply { setFps(60) }
        val stats0 = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        val stats1 = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }

        val sourceOwner = Any()
        val captureGen = lineage.beginCaptureGeneration(sourceOwner)
        lineage.onGlStarted(1L)
        lineage.onEncoderSurfaceAttached(1L, 1L)
        lineage.onEncoderStarted(1L, surfaceMode = true, resetTs = true)

        // Frame 1: captured at t=1002ms, scenePtsNs=100_000_000ns, GL clock=5_000_000_000ns, rebased to 0us
        nowMs = 1_002L
        val scenePts1 = 100_000_000L
        assertTrue(lineage.offerSceneFrame(captureGen, scenePts1, sampledScreen = true,
            captureSequence = 1L, producerTimestampNs = 50_000_000L, captureAcquiredAtMs = nowMs))
        lineage.onScenePresented(captureGen, scenePts1)

        val glPts1 = glTimestamp.getTimestamp(scenePts1, 5_000_000_000L)
        assertNotEquals(scenePts1, glPts1) // GlTimestamp rewrites the numeric presentation timestamp
        lineage.onGlFrameOffered(1L, 1L, scenePts1, glPts1, forced = false)
        lineage.onGlFramePresented(1L, 1L, glPts1)

        nowMs = 1_005L
        val firstTimestampUs = glPts1 / 1_000L
        val rebased1Us = (glPts1 / 1_000L) - firstTimestampUs // 0L on first frame
        assertEquals(0L, rebased1Us)
        lineage.onCodecFrameEncoded(1L, glPts1 / 1_000L, rebased1Us, flags = 1, size = 4096)

        nowMs = 1_008L
        successfulPacketWrite(stats0, video = true, keyframe = true, mediaPtsUs = rebased1Us) { 4096 }
        val match0 = lineage.match(0, "slot-0", stats0.snapshot(), nowMs)
        assertNotNull(match0)
        assertEquals(77L, match0!!.sessionId)
        assertEquals("shared", match0.encoderGroupId)
        assertEquals("slot-0", match0.destinationId)
        assertEquals(captureGen, match0.captureGeneration)
        assertEquals(1L, match0.captureSequence)
        assertEquals(50_000_000L, match0.producerTimestampNs)
        assertEquals(0L, match0.codecPtsUs)
        assertEquals(1_002L, match0.captureAcquiredAtMs)
        assertEquals(1_005L, match0.encodedAtMs)
        assertEquals(1_008L, match0.socketWriteAtMs)

        // Forced GL render of the same latched scene frame with drifted clock timestamp
        nowMs = 1_020L
        val glPts2 = glTimestamp.getTimestamp(scenePts1, 5_016_667_000L)
        assertTrue(glPts2 > glPts1)
        lineage.onGlFrameOffered(1L, 1L, scenePts1, glPts2, forced = true)
        lineage.onGlFramePresented(1L, 1L, glPts2)
        nowMs = 1_022L
        val rebased2Us = (glPts2 / 1_000L) - firstTimestampUs
        lineage.onCodecFrameEncoded(1L, glPts2 / 1_000L, rebased2Us, flags = 0, size = 2048)
        nowMs = 1_025L
        successfulPacketWrite(stats0, video = true, keyframe = false, mediaPtsUs = rebased2Us) { 2048 }
        successfulPacketWrite(stats1, video = true, keyframe = true, mediaPtsUs = rebased2Us) { 2048 }

        val matchForced0 = lineage.match(0, "slot-0", stats0.snapshot(), nowMs)
        val matchForced1 = lineage.match(1, "slot-1", stats1.snapshot(), nowMs)
        assertNotNull(matchForced0)
        assertNotNull(matchForced1)
        assertEquals(1L, matchForced0!!.captureSequence)
        assertEquals(1L, matchForced1!!.captureSequence)
        assertEquals(rebased2Us, matchForced1.codecPtsUs)
    }

    @Test
    fun sceneWithoutSampledScreenProducesSceneMatchButBlocksCaptureReadiness() {
        var nowMs = 2_000L
        val lineage = SharedVideoFrameLineage(sessionId = 10L, socketClockMs = { nowMs })
        val stats = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        val gen = lineage.beginCaptureGeneration(Any())
        lineage.onGlStarted(1L)
        lineage.onEncoderSurfaceAttached(1L, 1L)
        lineage.onEncoderStarted(1L, surfaceMode = true, resetTs = true)

        nowMs = 2_010L
        successfulPacketWrite(stats, video = true, config = true) { 10 }
        assertTrue(lineage.offerSceneFrame(gen, 10_000_000L, sampledScreen = false,
            captureSequence = 0L, producerTimestampNs = -1L, captureAcquiredAtMs = -1L))
        lineage.onScenePresented(gen, 10_000_000L)
        lineage.onGlFrameOffered(1L, 1L, 10_000_000L, 20_000_000L, forced = false)
        lineage.onGlFramePresented(1L, 1L, 20_000_000L)
        lineage.onCodecFrameEncoded(1L, 20_000L, 500L, flags = 1, size = 1000)
        nowMs = 2_015L
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 500L) { 1000 }

        val match = lineage.match(0, "slot-0", stats.snapshot(), nowMs)
        assertNotNull(match)
        assertNull(match!!.captureSequence)
        assertNull(match.producerTimestampNs)
        assertNull(match.captureAcquiredAtMs)

        val base = OutputAggregate.OutputStatus("Primary", OutputAggregate.OutputState.LIVE)
        val assessed = SessionMediaAssessment.shared(
            base, CapturePhase.ACTIVE, stats.snapshot(), null, audioRequired = false,
            audioEvidence = null, audioMatch = null, slot = 0, elapsedMs = nowMs, socketMs = nowMs,
            lineageMatch = match, captureRunning = true
        )
        assertFalse(assessed.directMediaReady)
        assertEquals(OutputAggregate.OutputState.DEGRADED, assessed.output.state)
        assertEquals(StreamHealth.UNKNOWN, assessed.output.health)
        assertTrue(assessed.output.detail.contains("screen capture was not sampled"))
    }

    @Test
    fun duplicateAndRegressingTimestampsPoisonStageCorrelation() {
        var nowMs = 1_000L
        // 1. Scene duplicate/regression
        val sceneLineage = SharedVideoFrameLineage(1L, socketClockMs = { nowMs })
        val gen = sceneLineage.beginCaptureGeneration(Any())
        sceneLineage.onGlStarted(1L); sceneLineage.onEncoderSurfaceAttached(1L, 1L)
        sceneLineage.onEncoderStarted(1L, true, true)
        assertTrue(sceneLineage.offerSceneFrame(gen, 10_000_000L, true, 1L, 100L, nowMs))
        assertFalse(sceneLineage.offerSceneFrame(gen, 10_000_000L, true, 2L, 200L, nowMs))
        sceneLineage.onScenePresented(gen, 10_000_000L)
        sceneLineage.onGlFrameOffered(1L, 1L, 10_000_000L, 50_000_000L, false)
        sceneLineage.onGlFramePresented(1L, 1L, 50_000_000L)
        nowMs = 1_005L
        sceneLineage.onCodecFrameEncoded(1L, 50_000L, 100L, 1, 500)
        val stats = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        nowMs = 1_010L
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 100L) { 500 }
        assertNull(sceneLineage.match(0, "slot-0", stats.snapshot(), nowMs))

        // 2. GL rewritten timestamp regression / collision
        val glLineage = SharedVideoFrameLineage(2L, socketClockMs = { nowMs })
        val gGen = glLineage.beginCaptureGeneration(Any())
        glLineage.onGlStarted(1L); glLineage.onEncoderSurfaceAttached(1L, 1L)
        glLineage.onEncoderStarted(1L, true, true)
        glLineage.offerSceneFrame(gGen, 10_000_000L, true, 1L, 100L, nowMs)
        glLineage.onScenePresented(gGen, 10_000_000L)
        glLineage.offerSceneFrame(gGen, 20_000_000L, true, 2L, 200L, nowMs)
        glLineage.onScenePresented(gGen, 20_000_000L)
        glLineage.onGlFrameOffered(1L, 1L, 10_000_000L, 50_000_000L, false)
        glLineage.onGlFramePresented(1L, 1L, 50_000_000L)
        // Same microsecond GL timestamp on second frame poisons GL correlation
        glLineage.onGlFrameOffered(1L, 1L, 20_000_000L, 50_000_500L, false)
        glLineage.onGlFramePresented(1L, 1L, 50_000_500L)
        nowMs = 1_015L
        glLineage.onCodecFrameEncoded(1L, 50_000L, 200L, 1, 500)
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 200L) { 500 }
        assertNull(glLineage.match(0, "slot-0", stats.snapshot(), nowMs))

        // 3. Codec output duplicate/regression or backwards clock
        val codecLineage = SharedVideoFrameLineage(3L, socketClockMs = { nowMs })
        val cGen = codecLineage.beginCaptureGeneration(Any())
        codecLineage.onGlStarted(1L); codecLineage.onEncoderSurfaceAttached(1L, 1L)
        codecLineage.onEncoderStarted(1L, true, true)
        codecLineage.offerSceneFrame(cGen, 10_000_000L, true, 1L, 100L, nowMs)
        codecLineage.onScenePresented(cGen, 10_000_000L)
        codecLineage.offerSceneFrame(cGen, 20_000_000L, true, 2L, 200L, nowMs)
        codecLineage.onScenePresented(cGen, 20_000_000L)
        codecLineage.onGlFrameOffered(1L, 1L, 10_000_000L, 30_000_000L, false)
        codecLineage.onGlFramePresented(1L, 1L, 30_000_000L)
        codecLineage.onGlFrameOffered(1L, 1L, 20_000_000L, 40_000_000L, false)
        codecLineage.onGlFramePresented(1L, 1L, 40_000_000L)
        nowMs = 1_020L
        codecLineage.onCodecFrameEncoded(1L, 30_000L, 300L, 1, 500)
        // Duplicate rebased output PTS 300L poisons encoder generation
        codecLineage.onCodecFrameEncoded(1L, 40_000L, 300L, 0, 500)
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 300L) { 500 }
        assertNull(codecLineage.match(0, "slot-0", stats.snapshot(), nowMs))
    }

    @Test
    fun droppedFramesSurviveWhileReorderedOrMutedOrUnlinkedFramesAreRejected() {
        var nowMs = 3_000L
        val lineage = SharedVideoFrameLineage(sessionId = 9L, socketClockMs = { nowMs })
        val stats = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        val gen = lineage.beginCaptureGeneration(Any())
        lineage.onGlStarted(1L); lineage.onEncoderSurfaceAttached(1L, 1L)
        lineage.onEncoderStarted(1L, true, true)

        // Frame 1: dropped by GL fpsLimiter
        nowMs = 3_002L
        lineage.offerSceneFrame(gen, 10_000_000L, true, 1L, 1_000L, nowMs)
        lineage.onScenePresented(gen, 10_000_000L)
        lineage.onGlFrameDropped(1L, 1L, 10_000_000L, 100_000_000L)

        // Frame 2: presented to GL, dropped inside MediaCodec
        nowMs = 3_004L
        lineage.offerSceneFrame(gen, 20_000_000L, true, 2L, 2_000L, nowMs)
        lineage.onScenePresented(gen, 20_000_000L)
        lineage.onGlFrameOffered(1L, 1L, 20_000_000L, 200_000_000L, false)
        lineage.onGlFramePresented(1L, 1L, 200_000_000L)

        // Frame 3: muted in GL
        nowMs = 3_006L
        lineage.offerSceneFrame(gen, 30_000_000L, true, 3L, 3_000L, nowMs)
        lineage.onScenePresented(gen, 30_000_000L)
        lineage.onGlFrameMuted(1L, 1L, 300_000_000L)
        lineage.onCodecFrameEncoded(1L, 300_000L, 100L, 1, 200)
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 100L) { 200 }
        assertNull(lineage.match(0, "slot-0", stats.snapshot(), nowMs)) // muted frame never matches capture

        // Frame 4: normal frame after drops & mute
        nowMs = 3_010L
        lineage.offerSceneFrame(gen, 40_000_000L, true, 4L, 4_000L, nowMs)
        lineage.onScenePresented(gen, 40_000_000L)
        lineage.onGlFrameOffered(1L, 1L, 40_000_000L, 400_000_000L, false)
        lineage.onGlFramePresented(1L, 1L, 400_000_000L)
        nowMs = 3_012L
        lineage.onCodecFrameEncoded(1L, 400_000L, 200L, 1, 900)
        nowMs = 3_015L
        successfulPacketWrite(stats, video = true, keyframe = false, mediaPtsUs = 200L) { 900 }
        val match4 = lineage.match(0, "slot-0", stats.snapshot(), nowMs)
        assertNotNull(match4)
        assertEquals(4L, match4!!.captureSequence)
        assertEquals(4_000L, match4.producerTimestampNs)

        // Frame 5: reordered rawInputPtsUs (350_000L < 400_000L) poisons codec lineage
        lineage.onCodecFrameEncoded(1L, 350_000L, 300L, 0, 900)
        assertNull(lineage.match(0, "slot-0", stats.snapshot(), nowMs))
    }

    @Test
    fun concurrentOutOfOrderCallbacksAndSwapCancellation() {
        var nowMs = 4_000L
        val lineage = SharedVideoFrameLineage(sessionId = 15L, socketClockMs = { nowMs })
        val stats = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        val gen = lineage.beginCaptureGeneration(Any())
        lineage.onGlStarted(1L); lineage.onEncoderSurfaceAttached(1L, 1L)
        lineage.onEncoderStarted(1L, true, true)

        // Race: Scene offers -> GL offers -> Codec encodes BEFORE GL swap or Scene swap returns
        nowMs = 4_005L
        assertTrue(lineage.offerSceneFrame(gen, 10_000_000L, true, 7L, 77_000L, nowMs))
        lineage.onGlFrameOffered(1L, 1L, 10_000_000L, 50_000_000L, false)
        nowMs = 4_008L
        lineage.onCodecFrameEncoded(1L, 50_000L, 1_000L, 1, 1200)
        nowMs = 4_010L
        successfulPacketWrite(stats, video = true, keyframe = true, mediaPtsUs = 1_000L) { 1200 }

        // Not complete until both swaps confirm presentation
        assertNull(lineage.match(0, "slot-0", stats.snapshot(), nowMs))
        lineage.onScenePresented(gen, 10_000_000L)
        assertNull(lineage.match(0, "slot-0", stats.snapshot(), nowMs))
        lineage.onGlFramePresented(1L, 1L, 50_000_000L)

        // Now both swaps have completed and propagated in O(1)
        val matched = lineage.match(0, "slot-0", stats.snapshot(), nowMs)
        assertNotNull(matched)
        assertEquals(7L, matched!!.captureSequence)

        // Next frame: GL swap fails (onGlFrameCancelled) after codec already encoded
        nowMs = 4_020L
        assertTrue(lineage.offerSceneFrame(gen, 20_000_000L, true, 8L, 88_000L, nowMs))
        lineage.onScenePresented(gen, 20_000_000L)
        lineage.onGlFrameOffered(1L, 1L, 20_000_000L, 60_000_000L, false)
        lineage.onCodecFrameEncoded(1L, 60_000L, 2_000L, 0, 1200)
        lineage.onGlFrameCancelled(1L, 1L, 60_000_000L)
        nowMs = 4_025L
        successfulPacketWrite(stats, video = true, keyframe = false, mediaPtsUs = 2_000L) { 1200 }
        assertNull(lineage.match(0, "slot-0", stats.snapshot(), nowMs))
    }

    @Test
    fun encoderSurfaceCaptureAndSessionReplacementsAndDestinationReconnection() {
        var nowMs = 5_000L
        val lineage = SharedVideoFrameLineage(sessionId = 31L, socketClockMs = { nowMs })
        val stats0 = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        val stats1 = DeliveryStats { nowMs }.apply { reset(); event(DeliveryStats.Event.PUBLISH_ACCEPTED) }

        val owner1 = Any()
        val capGen1 = lineage.beginCaptureGeneration(owner1)
        lineage.onGlStarted(1L); lineage.onEncoderSurfaceAttached(1L, 1L)
        lineage.onEncoderStarted(1L, true, true)

        nowMs = 5_010L
        lineage.offerSceneFrame(capGen1, 10_000_000L, true, 1L, 100L, nowMs)
        lineage.onScenePresented(capGen1, 10_000_000L)
        lineage.onGlFrameOffered(1L, 1L, 10_000_000L, 100_000_000L, false)
        lineage.onGlFramePresented(1L, 1L, 100_000_000L)
        nowMs = 5_015L
        lineage.onCodecFrameEncoded(1L, 100_000L, 500L, 1, 1000)
        nowMs = 5_020L
        successfulPacketWrite(stats0, video = true, keyframe = true, mediaPtsUs = 500L) { 1000 }
        successfulPacketWrite(stats1, video = true, keyframe = true, mediaPtsUs = 500L) { 1000 }
        assertNotNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs))
        assertNotNull(lineage.match(1, "slot-1", stats1.snapshot(), nowMs))

        // Destination 1 reconnects at 5_050ms: pre-reconnect frame (encoded at 5_015ms) must not qualify destination 1
        nowMs = 5_050L
        stats1.reset(); stats1.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        nowMs = 5_055L
        successfulPacketWrite(stats1, video = true, keyframe = true, mediaPtsUs = 500L) { 1000 }
        assertNotNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs)) // slot 0 unaffected
        assertNull(lineage.match(1, "slot-1", stats1.snapshot(), nowMs)) // slot 1 rejected (encodedAt <= eventMs)

        // Capture interruption invalidates owner1 immediately
        lineage.invalidateCaptureOwner(owner1)
        assertNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs))

        // tryClear() canvas frame during changeVideoSource (unoffered sourcePtsNs) is rejected
        lineage.onGlFrameOffered(1L, 1L, 999_999_000L, 110_000_000L, false)
        lineage.onGlFramePresented(1L, 1L, 110_000_000L)

        // Replacement capture owner2 + encoder reset + new surface attachment
        val owner2 = Any()
        val capGen2 = lineage.beginCaptureGeneration(owner2)
        lineage.onEncoderSurfaceDetached(1L, 1L)
        lineage.onEncoderStopped(1L)
        lineage.onEncoderStarted(2L, surfaceMode = true, resetTs = false)
        lineage.onEncoderReset(1L, 2L)
        lineage.onEncoderSurfaceAttached(1L, 2L)

        // Leftover old-source texture timestamp (10_000_000L from capGen1) on forced render is rejected
        lineage.onGlFrameOffered(1L, 2L, 10_000_000L, 120_000_000L, forced = true)
        lineage.onGlFramePresented(1L, 2L, 120_000_000L)
        nowMs = 5_060L
        lineage.onCodecFrameEncoded(2L, 120_000L, 600L, 1, 1000)
        successfulPacketWrite(stats0, video = true, keyframe = true, mediaPtsUs = 600L) { 1000 }
        assertNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs))

        // Fresh frame from owner2 (starts its own scenePtsNs epoch at 5_000_000L) succeeds on both destinations
        nowMs = 5_070L
        assertTrue(lineage.offerSceneFrame(capGen2, 5_000_000L, true, 1L, 500L, nowMs))
        lineage.onScenePresented(capGen2, 5_000_000L)
        lineage.onGlFrameOffered(1L, 2L, 5_000_000L, 130_000_000L, false)
        lineage.onGlFramePresented(1L, 2L, 130_000_000L)
        nowMs = 5_075L
        lineage.onCodecFrameEncoded(2L, 130_000L, 700L, 1, 1000)
        nowMs = 5_080L
        successfulPacketWrite(stats0, video = true, keyframe = true, mediaPtsUs = 700L) { 1000 }
        successfulPacketWrite(stats1, video = true, keyframe = true, mediaPtsUs = 700L) { 1000 }
        val rec0 = lineage.match(0, "slot-0", stats0.snapshot(), nowMs)
        val rec1 = lineage.match(1, "slot-1", stats1.snapshot(), nowMs)
        assertNotNull(rec0)
        assertNotNull(rec1)
        assertEquals(capGen2, rec0!!.captureGeneration)
        assertEquals(capGen2, rec1!!.captureGeneration)

        // Stale completion (>10_000ms after capture/encode/write) is rejected
        assertNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs + 10_000L))

        // Session retirement permanently disables matches
        lineage.retire()
        assertNull(lineage.match(0, "slot-0", stats0.snapshot(), nowMs))
    }
}
