package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test

class SharedCodecSocketLineageTest {
    @Test fun exactCodecPtsMustReachEachCurrentDestination() {
        var now = 1000L
        val a = DeliveryStats { now }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { now }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(17, 16)
        now = 1001
        lineage.encoded(1234, now)
        successfulPacketWrite(a, true, mediaPtsUs = 1234) { 100 }
        val matched = lineage.match(0, a.snapshot(), now)!!
        assertEquals(17L, matched.encoderOwnerId); assertEquals(0, matched.destinationSlot)
        assertEquals(1234L, matched.codecPtsUs); assertEquals(a.generation(), matched.senderGeneration)
        assertNull(lineage.match(1, b.snapshot(), now))
        successfulPacketWrite(b, true, mediaPtsUs = 1234) { 100 }
        assertNotNull(lineage.match(1, b.snapshot(), now))
        now = 1002
        a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertNull(lineage.match(0, a.snapshot(), now))
        successfulPacketWrite(a, true, mediaPtsUs = 1234) { 100 }
        assertNull(lineage.match(0, a.snapshot(), now)) // queued old-generation frame
        assertNotNull(lineage.match(1, b.snapshot(), now))
        now += 10_000
        assertNull(lineage.match(1, b.snapshot(), now))
    }

    @Test fun matchingDoesNotProveCaptureAndCannotPromoteLive() {
        var now = 100L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1)
        now = 101
        lineage.encoded(42, now)
        successfulPacketWrite(stats, true, mediaPtsUs = 42) { 100 }
        val evidence = lineage.match(0, stats.snapshot(), now)
        val output = SharedMediaEvidence.present(OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE), evidence)
        assertEquals(OutputAggregate.OutputState.DEGRADED, output.state)
        assertEquals(StreamHealth.UNKNOWN, output.health)
        assertTrue(output.detail.contains("matched a local destination write"))
        assertTrue(output.detail.contains("capture-to-socket video correlation unavailable"))
    }

    @Test fun rewrittenMissingDuplicateAndRegressingTimestampsAreNeverMatched() {
        var now = 100L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 101
        val tracker = SharedCodecSocketLineage(1)
        tracker.encoded(10, now)
        successfulPacketWrite(stats, true, mediaPtsUs = 11) { 100 }
        assertNull(tracker.match(0, stats.snapshot(), now))
        successfulPacketWrite(stats, true, mediaPtsUs = 10) { 100 }
        assertNotNull(tracker.match(0, stats.snapshot(), now))
        tracker.encoded(10, now)
        assertNull(tracker.match(0, stats.snapshot(), now))
        val regressing = SharedCodecSocketLineage(2)
        regressing.encoded(10, now); regressing.encoded(9, now)
        assertNull(regressing.match(0, stats.snapshot(), now))
        val missing = SharedCodecSocketLineage(3)
        missing.encoded(10, now); missing.encoded(-1, now)
        assertNull(missing.match(0, stats.snapshot(), now))
    }

    @Test fun aacFanoutIsDestinationSpecificAndCannotReuseVideoOrDuplicatePts() {
        var now = 100L
        val a = DeliveryStats { now }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { now }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = SharedCodecSocketLineage(8, 16, SharedCodecSocketLineage.Media.AUDIO)
        now++
        tracker.encoded(50, now)
        successfulPacketWrite(a, true, mediaPtsUs = 50) { 10 }
        assertNull(tracker.match(0, a.snapshot(), now)) // same PTS on video is not AAC
        successfulPacketWrite(a, false, mediaPtsUs = 51) { 10 }
        assertNull(tracker.match(0, a.snapshot(), now)) // rewritten AAC PTS
        successfulPacketWrite(a, false, mediaPtsUs = 50) { 10 }
        assertEquals(SharedCodecSocketLineage.Media.AUDIO, tracker.match(0, a.snapshot(), now)!!.media)
        assertNull(tracker.match(1, b.snapshot(), now))
        successfulPacketWrite(b, false, mediaPtsUs = 50) { 10 }
        assertNotNull(tracker.match(1, b.snapshot(), now))
        now++; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(a, false, mediaPtsUs = 50) { 10 }
        assertNull(tracker.match(0, a.snapshot(), now))
        assertNotNull(tracker.match(1, b.snapshot(), now))
        tracker.encoded(50, now)
        assertNull(tracker.match(1, b.snapshot(), now))
    }

    @Test fun boundedEvictionAndConcurrentRetirementNeverInventAMatch() {
        var now = 100L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        now = 101
        val tracker = SharedCodecSocketLineage(11, 16)
        for (pts in 1L..200L) tracker.encoded(pts, now)
        successfulPacketWrite(stats, true, mediaPtsUs = 1) { 10 }
        assertNull(tracker.match(0, stats.snapshot(), now))
        successfulPacketWrite(stats, true, mediaPtsUs = 200) { 10 }
        assertNotNull(tracker.match(0, stats.snapshot(), now))
        val start = java.util.concurrent.CountDownLatch(1)
        val worker = Thread {
            start.await()
            for (pts in 201L..500L) tracker.encoded(pts, now)
        }
        worker.start(); start.countDown(); tracker.retire(); worker.join(5000)
        assertFalse(worker.isAlive)
        assertNull(tracker.match(0, stats.snapshot(), now))
    }

    @Test fun failureFutureSocketWriteOldCodecAndRetiredOwnerAreUnknown() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val tracker = SharedCodecSocketLineage(4)
        now = 1001
        tracker.encoded(9, now)
        successfulPacketWrite(stats, true, mediaPtsUs = 9) { 10 }
        assertNull(tracker.match(0, stats.snapshot(), 999))
        assertNotNull(tracker.match(0, stats.snapshot(), now))
        stats.event(DeliveryStats.Event.WRITE_FAILED)
        assertNull(tracker.match(0, stats.snapshot(), now))
        stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(stats, true, mediaPtsUs = 9) { 10 }
        tracker.retire()
        assertNull(tracker.match(0, stats.snapshot(), now))
        tracker.encoded(10, 1000)
        assertNull(tracker.match(0, stats.snapshot(), now))
    }
}
