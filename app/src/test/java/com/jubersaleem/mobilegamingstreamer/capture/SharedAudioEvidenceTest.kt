package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class SharedAudioEvidenceTest {
    @Test fun oldOwnerAndOutOfOrderSamplesCannotReplaceCurrentEvidence() {
        val tracker = SharedAudioEvidence<Any> { 0L }
        val owner = Any(); val input = Any(); val oldOwner = Any()
        tracker.bind(owner, input)
        fun sample(who: Any, time: Long) = tracker.sample(who, time,
            { AudioCaptureProgress.State.LOCAL_PROGRESS }, { AudioEncodedProgress.State.LOCAL_PROGRESS })
        assertNull(sample(oldOwner, 10))
        val first = sample(owner, 100)!!
        assertNull(sample(owner, 99)); assertNull(sample(owner, 100))
        assertEquals(first, tracker.snapshot())
        tracker.bind(oldOwner, input)
        assertNull(tracker.snapshot())
        assertNull(sample(owner, 101))
        val next = sample(oldOwner, 102)!!
        assertTrue(next.sourceGeneration > first.sourceGeneration)
        tracker.invalidate(); assertNull(tracker.snapshot()); assertNull(sample(oldOwner, 103))
    }

    @Test fun replacementDuringSamplingCannotPublishOldInput() {
        val tracker = SharedAudioEvidence<Any> { 0L }
        val owner = Any(); val old = Any(); val next = Any()
        tracker.bind(owner, old)
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        val result = AtomicReference<AudioDeliveryHealth.Evidence?>()
        val codecCalls = java.util.concurrent.atomic.AtomicInteger()
        val worker = Thread {
            result.set(tracker.sample(owner, 100, {
                started.countDown(); check(release.await(5, TimeUnit.SECONDS))
                AudioCaptureProgress.State.LOCAL_PROGRESS
            }, { codecCalls.incrementAndGet(); AudioEncodedProgress.State.LOCAL_PROGRESS }))
        }
        worker.start()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        tracker.bind(owner, next)
        release.countDown(); worker.join(5000)
        assertFalse(worker.isAlive); assertNull(result.get()); assertNull(tracker.snapshot())
        assertEquals(0, codecCalls.get())
        val current = tracker.sample(owner, 200, { source ->
            assertTrue(source === next); AudioCaptureProgress.State.LOCAL_PROGRESS
        }, { AudioEncodedProgress.State.LOCAL_PROGRESS })
        assertEquals(current, tracker.snapshot())
    }

    @Test fun replacementRequiresCodecOutputStrictlyAfterNewInputBinding() {
        var now = 1000L
        val owner = Any(); val tracker = SharedAudioEvidence<Any> { now }
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        tracker.bind(owner, Any())
        now = 1001; lineage.encoded(10, now); successfulPacketWrite(stats, false, mediaPtsUs = 10) { 100 }
        val oldMatch = lineage.match(0, stats.snapshot(), now)!!
        now = 1002; tracker.bind(owner, Any())
        val evidence = tracker.sample(owner, 2000, { AudioCaptureProgress.State.LOCAL_PROGRESS },
            { AudioEncodedProgress.State.LOCAL_PROGRESS })!!
        val live = OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, evidence,
            stats.snapshot(), 2000, now, oldMatch, 0).health)
        // Equal clock milliseconds cannot establish ordering either.
        lineage.encoded(11, now); successfulPacketWrite(stats, false, mediaPtsUs = 11) { 100 }
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, evidence,
            stats.snapshot(), 2000, now, lineage.match(0, stats.snapshot(), now), 0).health)
        now = 1003; lineage.encoded(12, now); successfulPacketWrite(stats, false, mediaPtsUs = 12) { 100 }
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, true, evidence,
            stats.snapshot(), 2000, now, lineage.match(0, stats.snapshot(), now), 0).state)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true,
            evidence.copy(sourceBoundAtSocketMs = -1), stats.snapshot(), 2000, now,
            lineage.match(0, stats.snapshot(), now), 0).health)
    }

    @Test fun sharedSocketsAreEvaluatedSeparatelyWithoutClearingVideoUncertainty() {
        val tracker = SharedAudioEvidence<Any> { 1000L }; val owner = Any()
        tracker.bind(owner, Any())
        val evidence = tracker.sample(owner, 1000, { AudioCaptureProgress.State.LOCAL_PROGRESS },
            { AudioEncodedProgress.State.LOCAL_PROGRESS })
        var now = 1000L
        val a = DeliveryStats { now }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { now }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        now++; lineage.encoded(100, now); successfulPacketWrite(a, false, mediaPtsUs = 100) { 100 }
        val video = SharedMediaEvidence.present(OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE))
        val withAudio = AudioDeliveryHealth.present(video, true, evidence, a.snapshot(), 1000, now, lineage.match(0, a.snapshot(), now), 0)
        val missingAudio = AudioDeliveryHealth.present(video.copy(label = "b"), true, evidence, b.snapshot(), 1000, now, lineage.match(1, b.snapshot(), now), 1)
        assertEquals(StreamHealth.UNKNOWN, withAudio.health)
        assertTrue(withAudio.detail.contains("correlation unavailable"))
        assertFalse(withAudio.detail.contains("AAC codec-to-destination correlation unavailable"))
        assertTrue(missingAudio.detail.contains("AAC socket"))
        assertTrue(missingAudio.detail.contains("correlation unavailable"))
        tracker.invalidate()
        assertTrue(AudioDeliveryHealth.present(video, true, tracker.snapshot(), a.snapshot(), 1000, 1000)
            .detail.contains("unavailable or stale"))
    }
}
