package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test

class VideoFrameLineageTest {
    @Test fun exactMediaIdentityRequiresEveryStageAndCurrentSocketWrite() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = VideoFrameLineage(12)
        assertTrue(tracker.offer(12_345_000, 1, 42, 99_000))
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
        val tracker = VideoFrameLineage(22)
        val a = DeliveryStats { 1000L }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { 1000L }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        tracker.offer(2_000_000, 1, 1, 123); tracker.rendered(2_000_000, true)
        tracker.presented(2_000_000); tracker.encoded(2000)
        successfulPacketWrite(a, true, mediaPtsUs = 2000) { 20 }
        assertNotNull(tracker.match(1, a.snapshot(), 1000, 17, "group", "a"))
        assertNull(tracker.match(1, b.snapshot(), 1000, 17, "group", "a"))
        successfulPacketWrite(b, true, mediaPtsUs = 2000) { 20 }
        val sibling = tracker.match(1, b.snapshot(), 1000, 18, "group", "b")!!
        assertEquals(18L, sibling.transportGeneration); assertEquals("group", sibling.encoderGroupId); assertEquals("b", sibling.destinationId)
        assertEquals(a.generation(), sibling.senderGeneration) // separate clients may reuse this number
        a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertNull(tracker.match(1, a.snapshot(), 1000, 17, "group", "a"))
        assertNotNull(tracker.match(1, b.snapshot(), 1000, 17, "group", "a"))
    }
    @Test fun failedOrConfigSocketWriteCannotStandInForMedia() {
        val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = VideoFrameLineage(3)
        tracker.offer(9_000_000, 1, 1, 5); tracker.rendered(9_000_000, true)
        tracker.presented(9_000_000); tracker.encoded(9000)
        successfulPacketWrite(stats, true, config = true, mediaPtsUs = 9000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
        try { successfulPacketWrite(stats, true, mediaPtsUs = 9000) { error("write failed") } } catch (_: Exception) { }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
        assertEquals(null, stats.snapshot().lastVideoMediaPtsUs)
    }
    @Test fun screenNotSampledHasNoCaptureIdentityAndUnknownCaptureNeverProvesScreen() {
        val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = VideoFrameLineage(7)
        tracker.offer(1_000_000, 1, 0, -1); tracker.rendered(1_000_000, false)
        tracker.presented(1_000_000); tracker.encoded(1000)
        successfulPacketWrite(stats, true, mediaPtsUs = 1000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a")!!.captureSequence)
        tracker.offer(2_000_000, 1, 0, -1); tracker.rendered(2_000_000, true)
        tracker.presented(2_000_000); tracker.encoded(2000)
        successfulPacketWrite(stats, true, mediaPtsUs = 2000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
    }
    @Test fun collisionDuplicateStaleAndOutOfOrderEvidenceNeverCreateMatches() {
        val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = VideoFrameLineage(9, 16)
        tracker.offer(3_000_000, 1, 1, 1); tracker.rendered(3_000_000, true)
        tracker.presented(3_000_000); tracker.encoded(3000); tracker.encoded(3000)
        successfulPacketWrite(stats, true, mediaPtsUs = 3000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
        tracker.offer(4_000_000, 1, 2, 2); tracker.rendered(4_000_000, true)
        tracker.presented(4_000_000); tracker.encoded(4000)
        assertFalse(tracker.offer(4_000_999, 1, 3, 3))
        successfulPacketWrite(stats, true, mediaPtsUs = 4000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
        tracker.offer(5_000_000, 1, 4, 4); tracker.cancel(5_000_000)
        tracker.rendered(5_000_000, true); tracker.presented(5_000_000); tracker.encoded(5000)
        successfulPacketWrite(stats, true, mediaPtsUs = 5000) { 100 }
        assertNull(tracker.match(1, stats.snapshot(), 1000, 17, "group", "a"))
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
}
