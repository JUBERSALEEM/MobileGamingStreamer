package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test

class VideoFrameLineageTest {
    @Test fun exactMediaIdentityRequiresEveryStageAndCurrentSocketWrite() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(12, socketClockMs = { now })
        assertTrue(tracker.offer(12_345_000, 1, 42, 99_000, 1001))
        tracker.rendered(12_345_000, true)
        tracker.encoded(12_345) // codec callback may race swap completion
        successfulPacketWrite(stats, true, generation = stats.generation(), mediaPtsUs = 12_345) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        tracker.presented(12_345_000)
        val match = tracker.match(1, stats.snapshot(), now, 17, "group", "a")!!
        assertEquals(12L, match.sessionId); assertEquals(42L, match.captureSequence)
        assertEquals(99_000L, match.producerTimestampNs); assertEquals(17L, match.transportGeneration); assertEquals(stats.generation(), match.senderGeneration)
        assertNull(tracker.match(2, stats.snapshot(), now, 17, "group", "a"))
        now += 10_000; assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
    }
    @Test fun sharedCodecTracksEachDestinationAndReconnectIndependently() {
        var now = 1000L
        val a = DeliveryStats { now }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { now }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(22, socketClockMs = { now })
        tracker.offer(2_000_000, 1, 1, 123, 1001); tracker.rendered(2_000_000, true)
        tracker.presented(2_000_000); tracker.encoded(2000)
        successfulPacketWrite(a, true, mediaPtsUs = 2000) { 20 }
        assertNotNull(tracker.match(1, a.snapshot(), now, 17, "group", "a"))
        assertNull(tracker.match(1, b.snapshot(), now, 17, "group", "a"))
        successfulPacketWrite(b, true, mediaPtsUs = 2000) { 20 }
        val sibling = tracker.match(1, b.snapshot(), now, 18, "group", "b")!!
        assertEquals(18L, sibling.transportGeneration); assertEquals("group", sibling.encoderGroupId); assertEquals("b", sibling.destinationId)
        assertEquals(a.generation(), sibling.senderGeneration) // separate clients may reuse this number
        a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertNull(tracker.match(1, a.snapshot(), now, 17, "group", "a"))
        assertNotNull(tracker.match(1, b.snapshot(), now, 17, "group", "a"))
    }
    @Test fun failedOrConfigSocketWriteCannotStandInForMedia() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(3, socketClockMs = { now })
        tracker.offer(9_000_000, 1, 1, 5, 1001); tracker.rendered(9_000_000, true)
        tracker.presented(9_000_000); tracker.encoded(9000)
        successfulPacketWrite(stats, true, config = true, mediaPtsUs = 9000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        try { successfulPacketWrite(stats, true, mediaPtsUs = 9000) { error("write failed") } } catch (_: Exception) { }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        assertEquals(null, stats.snapshot().lastVideoMediaPtsUs)
    }
    @Test fun screenNotSampledHasNoCaptureIdentityAndUnknownCaptureNeverProvesScreen() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(7, socketClockMs = { now })
        tracker.offer(1_000_000, 1, 0, -1, 1001); tracker.rendered(1_000_000, false)
        tracker.presented(1_000_000); tracker.encoded(1000)
        successfulPacketWrite(stats, true, mediaPtsUs = 1000) { 100 }
        val sceneOnly = tracker.match(1, stats.snapshot(), now, 17, "group", "a")!!
        assertNull(sceneOnly.captureSequence)
        val status = VideoLineageHealth.present(OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE), sceneOnly)
        assertEquals(OutputAggregate.OutputState.DEGRADED, status.state)
        assertEquals(StreamHealth.UNKNOWN, status.health)
        assertTrue(status.detail.contains("not sampled"))
        tracker.offer(2_000_000, 1, 0, -1, 1001); tracker.rendered(2_000_000, true)
        tracker.presented(2_000_000); tracker.encoded(2000)
        successfulPacketWrite(stats, true, mediaPtsUs = 2000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
    }
    @Test fun collisionDuplicateStaleAndOutOfOrderEvidenceNeverCreateMatches() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(9, 16, socketClockMs = { now })
        tracker.offer(3_000_000, 1, 1, 1, 1001); tracker.rendered(3_000_000, true)
        tracker.presented(3_000_000); tracker.encoded(3000); tracker.encoded(3000)
        successfulPacketWrite(stats, true, mediaPtsUs = 3000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        tracker.offer(4_000_000, 1, 2, 2, 1001); tracker.rendered(4_000_000, true)
        tracker.presented(4_000_000); tracker.encoded(4000)
        assertFalse(tracker.offer(4_000_999, 1, 3, 3, 1001))
        successfulPacketWrite(stats, true, mediaPtsUs = 4000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        tracker.offer(5_000_000, 1, 4, 4, 1001); tracker.cancel(5_000_000)
        tracker.rendered(5_000_000, true); tracker.presented(5_000_000); tracker.encoded(5000)
        successfulPacketWrite(stats, true, mediaPtsUs = 5000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
    }
    @Test fun cancelledOrEvictedOfferPtsCannotBeReusedByLateCallbacks() {
        var now = 1001L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now++
        val tracker = VideoFrameLineage(23, 16, socketClockMs = { now })
        assertTrue(tracker.offer(1_000_000, 1, 1, 10, now))
        tracker.cancel(1_000_000)
        assertFalse(tracker.offer(1_000_999, 1, 2, 20, now))
        tracker.rendered(1_000_000, true); tracker.presented(1_000_000); tracker.encoded(1000)
        successfulPacketWrite(stats, true, mediaPtsUs = 1000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 1, "g", "a"))
        // Find a distinct PTS mapping to the same bounded hash slot.
        fun slot(pts: Long): Long {
            var x = pts xor (pts ushr 33); x *= -49064778989728563L
            x = x xor (x ushr 33); return (x and Long.MAX_VALUE) % 16
        }
        val collision = (2L..10_000L).first { slot(it * 1000) == slot(1000) }
        val evicted = VideoFrameLineage(25, 16, socketClockMs = { now })
        assertTrue(evicted.offer(1_000_000, 1, 1, 10, now))
        assertTrue(evicted.offer(collision * 1_000_000, 1, collision, collision, now))
        assertFalse(evicted.offer(1_000_000, 1, 50, 50, now))
        evicted.rendered(1_000_000, true); evicted.presented(1_000_000); evicted.encoded(1000)
        assertNull(evicted.match(1, stats.snapshot(), now, 1, "g", "a"))
    }

    @Test fun codecTimestampRegressionOrClockRegressionPoisonsWholeOwner() {
        for (regressClock in listOf(false, true)) {
            var now = 1000L
            val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
            now = 1005
            val tracker = VideoFrameLineage(24, socketClockMs = { now })
            tracker.offer(1_000_000, 1, 1, 10, now); tracker.rendered(1_000_000, true); tracker.presented(1_000_000)
            tracker.encoded(1000)
            successfulPacketWrite(stats, true, mediaPtsUs = 1000) { 100 }
            assertNotNull(tracker.match(1, stats.snapshot(), now, 1, "g", "a"))
            if (regressClock) { now = 1004; tracker.encoded(2000) } else tracker.encoded(999)
            now = 1006
            assertNull(tracker.match(1, stats.snapshot(), now, 1, "g", "a"))
            tracker.offer(3_000_000, 1, 3, 30, now); tracker.rendered(3_000_000, true)
            tracker.presented(3_000_000); tracker.encoded(3000)
            successfulPacketWrite(stats, true, mediaPtsUs = 3000) { 100 }
            assertNull(tracker.match(1, stats.snapshot(), now, 1, "g", "a"))
        }
    }

    @Test fun freshCodecAndSocketCannotHideOldCaptureAcquisition() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = VideoFrameLineage(20, socketClockMs = { now })
        val captureAt = 1001L
        now = 11001 // renderer keeps repeating the same old captured frame
        tracker.offer(6_000_000, 1, 4, 99, captureAt)
        tracker.rendered(6_000_000, true); tracker.presented(6_000_000); tracker.encoded(6000)
        successfulPacketWrite(stats, true, mediaPtsUs = 6000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        // A newly acquired producer frame can establish fresh local lineage.
        now = 11002
        tracker.offer(7_000_000, 1, 5, 100, now)
        tracker.rendered(7_000_000, true); tracker.presented(7_000_000); tracker.encoded(7000)
        successfulPacketWrite(stats, true, mediaPtsUs = 7000) { 100 }
        val fresh = tracker.match(1, stats.snapshot(), now, 17, "group", "a")!!
        assertEquals(now, fresh.captureAcquiredAtMs)
        assertEquals(now, fresh.encodedAtMs)
    }

    @Test fun reconnectCannotReuseQueuedPrePublishCodecOutput() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(21, socketClockMs = { now })
        tracker.offer(8_000_000, 1, 1, 9, now)
        tracker.rendered(8_000_000, true); tracker.presented(8_000_000); tracker.encoded(8000)
        successfulPacketWrite(stats, true, mediaPtsUs = 8000) { 100 }
        assertNotNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a"))
        now = 1002; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(stats, true, mediaPtsUs = 8000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 18, "group", "a"))
        now = 1003
        tracker.offer(9_000_000, 1, 2, 10, now)
        tracker.rendered(9_000_000, true); tracker.presented(9_000_000); tracker.encoded(9000)
        successfulPacketWrite(stats, true, mediaPtsUs = 9000) { 100 }
        assertNotNull(tracker.match(1, stats.snapshot(), now, 18, "group", "a"))
    }

    @Test fun unknownCorrelationDoesNotHideFailureOrStopSession() {
        val base = OutputAggregate.OutputStatus("A", OutputAggregate.OutputState.LIVE)
        val held = VideoLineageHealth.present(base, null)
        assertEquals(OutputAggregate.OutputState.DEGRADED, held.state)
        assertEquals(StreamHealth.UNKNOWN, held.health)
        assertTrue(OutputAggregate.combine(held, null).alive)
        val failure = base.copy(state = OutputAggregate.OutputState.FAILED)
        assertEquals(failure, VideoLineageHealth.present(failure, null))
    }

    @Test fun encoderGenerationAdvanceFencesOldCodecFramesAndVerifiesNewGeneration() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 1001
        val tracker = VideoFrameLineage(30, socketClockMs = { now })
        tracker.offer(1_000_000, 1, 1, 10, now)
        tracker.rendered(1_000_000, true)
        tracker.presented(1_000_000)
        tracker.encoded(1000, 1L)
        successfulPacketWrite(stats, true, mediaPtsUs = 1000) { 100 }
        val gen1Match = tracker.match(1, stats.snapshot(), now, 17, "group", "a", expectedEncoderGeneration = 1L)!!
        assertEquals(1L, gen1Match.encoderGeneration)
        assertTrue(gen1Match.sampledScreen)

        // Advance encoder generation on live profile switch (1 -> 2)
        tracker.advanceEncoderGeneration(2L)
        // Old generation frame must not satisfy expectedEncoderGeneration = 2L
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a", expectedEncoderGeneration = 2L))
        // Late callback from old encoder generation (1L) must be fenced out
        now = 1002
        tracker.offer(2_000_000, 1, 2, 20, now)
        tracker.rendered(2_000_000, true)
        tracker.presented(2_000_000)
        tracker.encoded(2000, 1L)
        successfulPacketWrite(stats, true, mediaPtsUs = 2000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), now, 17, "group", "a", expectedEncoderGeneration = 2L))

        // Frame encoded by new encoder generation (2L) matches expectedEncoderGeneration = 2L
        now = 1003
        tracker.offer(3_000_000, 1, 3, 30, now)
        tracker.rendered(3_000_000, true)
        tracker.presented(3_000_000)
        tracker.encoded(3000, 2L)
        successfulPacketWrite(stats, true, mediaPtsUs = 3000) { 100 }
        val gen2Match = tracker.match(1, stats.snapshot(), now, 17, "group", "a", expectedEncoderGeneration = 2L)!!
        assertEquals(2L, gen2Match.encoderGeneration)
        assertTrue(gen2Match.sampledScreen)
    }
}
