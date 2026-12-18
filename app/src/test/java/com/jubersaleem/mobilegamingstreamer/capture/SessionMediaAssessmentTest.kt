package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import org.junit.Assert.*
import org.junit.Test

class SessionMediaAssessmentTest {
    @Test fun actualCorrelationsFeedOneAssessmentAndMediaReadiness() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val video = VideoFrameLineage(1, socketClockMs = { now })
        val audio = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        val base = OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE,
            providerIdentity = RtmpProviderIdentity.YOUTUBE)
        val evidence = AudioDeliveryHealth.Evidence(2000, AudioCaptureProgress.State.LOCAL_PROGRESS,
            AudioEncodedProgress.State.LOCAL_PROGRESS, 1, 1000)
        now = 1001
        successfulPacketWrite(stats, true, config = true) { 10 }
        video.offer(1_000_000, 1, 1, 123, now); video.rendered(1_000_000, true)
        video.presented(1_000_000); video.encoded(1000)
        successfulPacketWrite(stats, true, keyframe = true, mediaPtsUs = 1000) { 100 }
        audio.encoded(20, now); successfulPacketWrite(stats, false, mediaPtsUs = 20) { 100 }
        val snapshot = stats.snapshot()
        val vm = video.match(1, snapshot, now, 1, "group", "a")!!
        val am = audio.match(0, snapshot, now)!!
        fun direct(b: OutputAggregate.OutputStatus = base, capture: Boolean = true,
            phase: CapturePhase = CapturePhase.ACTIVE, v: VideoFrameLineage.Match? = vm,
            a: SharedCodecSocketLineage.Match? = am) = SessionMediaAssessment.direct(
                b, phase, capture, snapshot, v, true, evidence, a, 0, 2000, now)
        val healthy = direct()
        assertEquals(OutputAggregate.OutputState.LIVE, healthy.output.state)
        assertEquals(RtmpProviderIdentity.YOUTUBE, healthy.output.providerIdentity)
        assertTrue(healthy.directMediaReady)
        assertFalse(direct(capture = false).directMediaReady)
        assertEquals(StreamHealth.UNKNOWN, direct(capture = false).output.health)
        assertFalse(direct(phase = CapturePhase.RECOVERING).directMediaReady)
        assertEquals(OutputAggregate.OutputState.DEGRADED, direct(phase = CapturePhase.RECOVERING).output.state)
        assertFalse(direct(v = null).directMediaReady)
        assertFalse(direct(a = null).directMediaReady)
        assertFalse(direct(v = vm.copy(codecPtsUs = 999)).directMediaReady)
        assertFalse(direct(v = vm.copy(captureAcquiredAtMs = 1002)).directMediaReady)
        assertEquals(StreamHealth.UNKNOWN, direct(v = vm.copy(senderGeneration = vm.senderGeneration + 1)).output.health)
        assertTrue(SessionMediaAssessment.direct(base, CapturePhase.ACTIVE, true, snapshot, vm,
            false, null, null, 0, 2000, now).directMediaReady) // audio intentionally disabled
        // Local media eligibility must not erase pressure: pressure assessment
        // remains degraded while the transport policy may still reduce bitrate.
        val pressured = direct(b = base.copy(health = StreamHealth.DEGRADED))
        assertEquals(StreamHealth.DEGRADED, pressured.transport.health)
        assertTrue(pressured.directMediaReady)
        val sharedTracker = SharedCodecSocketLineage(2)
        sharedTracker.encoded(1000, now)
        val sharedMatch = sharedTracker.match(0, snapshot, now)!!
        val shared = SessionMediaAssessment.shared(base, CapturePhase.ACTIVE, snapshot,
            sharedMatch, true, evidence, am, 0, 2000, now)
        assertFalse(shared.directMediaReady)
        assertEquals(StreamHealth.UNKNOWN, shared.output.health)
        assertTrue(shared.output.detail.contains("capture-to-socket"))
        assertTrue(shared.video.detail.contains("matched a local destination"))
        val sharedVerified = SessionMediaAssessment.shared(base, CapturePhase.ACTIVE, snapshot,
            sharedMatch, true, evidence, am, 0, 2000, now, lineageMatch = vm, captureRunning = true)
        assertTrue(sharedVerified.directMediaReady)
        assertEquals(OutputAggregate.OutputState.LIVE, sharedVerified.output.state)
        assertEquals(RtmpProviderIdentity.YOUTUBE, sharedVerified.output.providerIdentity)
        assertFalse(SessionMediaAssessment.shared(base, CapturePhase.ACTIVE, snapshot,
            sharedMatch, true, evidence, am, 0, 2000, now, lineageMatch = vm, captureRunning = false).directMediaReady)
        val wrongSlot = SessionMediaAssessment.shared(base, CapturePhase.ACTIVE, snapshot,
            sharedMatch, true, evidence, am, 1, 2000, now)
        assertTrue(wrongSlot.video.detail.contains("Codec-to-socket frame correlation unavailable"))
    }

    @Test fun destinationFailureAndUnknownVideoAreNotHiddenByOtherLegs() {
        val base = OutputAggregate.OutputStatus("a", OutputAggregate.OutputState.LIVE,
            health = StreamHealth.DEGRADED, detail = "Queue pressure")
        val video = VideoLineageHealth.present(base.copy(state = OutputAggregate.OutputState.DEGRADED), null)
        assertEquals(StreamHealth.DEGRADED, video.health)
        assertTrue(video.detail.contains("Queue pressure")); assertTrue(video.detail.contains("correlation unavailable"))
        val failed = base.copy(state = OutputAggregate.OutputState.FAILED, detail = "Rejected")
        val result = SessionMediaAssessment.direct(failed, CapturePhase.RECOVERING, false,
            null, null, true, null, null, 0, 100, 100)
        assertEquals(failed, result.output)
        assertFalse(result.directMediaReady)
        val sibling = OutputAggregate.OutputStatus("b", OutputAggregate.OutputState.LIVE)
        val combined = OutputAggregate.combine(failed, sibling)
        assertTrue(combined.live); assertTrue(combined.alive)
    }
}
