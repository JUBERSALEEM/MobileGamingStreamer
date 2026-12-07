package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import com.pedro.rtmp.rtmp.successfulPacketWrite
import org.junit.Assert.*
import org.junit.Test

class AudioDeliveryHealthTest {
    private val live = OutputAggregate.OutputStatus("destination", OutputAggregate.OutputState.LIVE)
    private val progress = AudioDeliveryHealth.Evidence(1000, AudioCaptureProgress.State.LOCAL_PROGRESS,
        AudioEncodedProgress.State.LOCAL_PROGRESS, 1, 0)

    @Test fun audioInputCodecAndEachSocketAreIndependentRequirements() {
        var now = 1000L
        val a = DeliveryStats { now }; a.reset(); a.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val b = DeliveryStats { now }; b.reset(); b.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        now++; lineage.encoded(55, now); successfulPacketWrite(a, false, mediaPtsUs = 55) { 100 }
        val match = lineage.match(0, a.snapshot(), now)
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, true, progress, a.snapshot(), 1000, now, match, 0).state)
        val missing = AudioDeliveryHealth.present(live, true, progress, b.snapshot(), 1000, now, lineage.match(1, b.snapshot(), now), 1)
        assertEquals(OutputAggregate.OutputState.DEGRADED, missing.state)
        assertTrue(missing.detail.contains("AAC socket"))
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, false, null, null, 1000, now).state)
        val unknown = AudioDeliveryHealth.present(live, true, progress, a.snapshot(), 1000, now)
        assertEquals(StreamHealth.UNKNOWN, unknown.health)
        assertTrue(unknown.detail.contains("codec-to-destination"))
    }
    @Test fun silenceAndCodecOutputCannotHideStalledOrUnknownInput() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        now++; lineage.encoded(55, now); successfulPacketWrite(stats, false, mediaPtsUs = 55) { 100 }
        val match = lineage.match(0, stats.snapshot(), now)
        val stalled = AudioDeliveryHealth.present(live, true,
            progress.copy(capture = AudioCaptureProgress.State.STALLED), stats.snapshot(), 1000, now, match, 0)
        assertEquals(OutputAggregate.OutputState.DEGRADED, stalled.state)
        assertTrue(stalled.detail.contains("input stalled")); assertEquals(StreamHealth.DEGRADED, stalled.health)
        val unknown = AudioDeliveryHealth.present(live, true, progress.copy(capture = null), stats.snapshot(), 1000, now, match, 0)
        assertEquals(StreamHealth.UNKNOWN, unknown.health)
        val codec = AudioDeliveryHealth.present(live, true, progress.copy(encoded = AudioEncodedProgress.State.STALLED), stats.snapshot(), 1000, now, match, 0)
        assertTrue(codec.detail.contains("AAC encoder stalled"))
    }
    @Test fun staleOrFutureEvidenceAndFailedTransportDoNotAppearHealthy() {
        var now = 1000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val lineage = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        now++; lineage.encoded(55, now); successfulPacketWrite(stats, false, mediaPtsUs = 55) { 100 }
        val match = lineage.match(0, stats.snapshot(), now)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 7000, now, match, 0).health)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, 999, match, 0).health)
        val failed = live.copy(state = OutputAggregate.OutputState.FAILED)
        assertEquals(failed, AudioDeliveryHealth.present(failed, true, null, null, 1000, now))
        val videoBad = live.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.DEGRADED, detail = "Video stalled.")
        val both = AudioDeliveryHealth.present(videoBad, true, null, null, 1000, now)
        assertEquals(StreamHealth.DEGRADED, both.health)
        assertTrue(both.detail.contains("Video stalled")); assertTrue(both.detail.contains("Audio"))
    }

    @Test fun oldQueuedAudioWrongMediaAndChangedSenderNeverQualify() {
        var now = 100L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        val audio = SharedCodecSocketLineage(1, media = SharedCodecSocketLineage.Media.AUDIO)
        audio.encoded(10, now) // at publish is ambiguous
        now++; successfulPacketWrite(stats, false, mediaPtsUs = 10) { 100 }
        assertNull(audio.match(0, stats.snapshot(), now))
        now++; audio.encoded(11, now); successfulPacketWrite(stats, false, mediaPtsUs = 11) { 100 }
        val match = audio.match(0, stats.snapshot(), now)!!
        assertEquals(OutputAggregate.OutputState.LIVE, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, now, match, 0).state)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, now, match, 1).health)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress.copy(sourceGeneration = 0), stats.snapshot(), 1000, now, match, 0).health)
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, now,
            match.copy(media = SharedCodecSocketLineage.Media.VIDEO), 0).health)
        now++; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        successfulPacketWrite(stats, false, mediaPtsUs = 11) { 100 }
        assertNull(audio.match(0, stats.snapshot(), now))
        assertEquals(StreamHealth.UNKNOWN, AudioDeliveryHealth.present(live, true, progress, stats.snapshot(), 1000, now, match, 0).health)
    }
}
