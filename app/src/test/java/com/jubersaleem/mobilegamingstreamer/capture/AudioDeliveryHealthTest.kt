package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test

class AudioDeliveryHealthTest {
    private val live = OutputAggregate.OutputStatus("destination", OutputAggregate.OutputState.LIVE)
    private val progress = AudioDeliveryHealth.Evidence(1000, AudioCaptureProgress.State.LOCAL_PROGRESS,
        AudioEncodedProgress.State.LOCAL_PROGRESS, 1)
    @Test fun audioInputCodecAndEachSocketAreIndependentRequirements() {
        val a = DeliveryStats { 1000L }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { 1000L }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(a, false, mediaPtsUs = 55) { 100 }
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, true, progress, a.snapshot(), 1000, 1000).state)
        val missing = AudioDeliveryHealth.present(live, true, progress, b.snapshot(), 1000, 1000)
        assertEquals(OutputAggregate.OutputState.DEGRADED, missing.state)
        assertTrue(missing.detail.contains("AAC socket"))
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, false, null, null, 1000, 1000).state)
    }
    @Test fun silenceAndCodecOutputCannotHideStalledOrUnknownInput() {
        val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(stats, false, mediaPtsUs = 55) { 100 }
        val stalled = AudioDeliveryHealth.present(live, true,
            progress.copy(capture = AudioCaptureProgress.State.STALLED), stats.snapshot(), 1000, 1000)
        assertEquals(OutputAggregate.OutputState.DEGRADED, stalled.state)
        assertTrue(stalled.detail.contains("input stalled")); assertEquals(StreamHealth.DEGRADED, stalled.health)
        val unknown = AudioDeliveryHealth.present(live, true, progress.copy(capture = null), stats.snapshot(), 1000, 1000)
        assertEquals(StreamHealth.UNKNOWN, unknown.health)
        val codec = AudioDeliveryHealth.present(live, true, progress.copy(encoded = AudioEncodedProgress.State.STALLED), stats.snapshot(), 1000, 1000)
        assertTrue(codec.detail.contains("AAC encoder stalled"))
    }
    @Test fun staleOrFutureEvidenceAndFailedTransportDoNotAppearHealthy() {
        val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(stats, false, mediaPtsUs = 55) { 100 }
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 7000, 1000).health)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, 999).health)
        val failed = live.copy(state = OutputAggregate.OutputState.FAILED)
        assertEquals(failed, AudioDeliveryHealth.present(failed, true, null, null, 1000, 1000))
        val videoBad = live.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.DEGRADED, detail = "Video stalled.")
        val both = AudioDeliveryHealth.present(videoBad, true, null, null, 1000, 1000)
        assertEquals(StreamHealth.DEGRADED, both.health)
        assertTrue(both.detail.contains("Video stalled")); assertTrue(both.detail.contains("Audio"))
    }
}
