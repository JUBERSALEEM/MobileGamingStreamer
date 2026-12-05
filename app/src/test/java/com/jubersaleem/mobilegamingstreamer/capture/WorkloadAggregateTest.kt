package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T06 aggregate workload contract: encoded pixel rate is per encoder GROUP, uplink is
 * per DESTINATION. Pure Kotlin — no device, no thermal measurement.
 */
class WorkloadAggregateTest {
    private fun p(quality: String = "1440p", fps: Int = 30, orientation: OutputOrientation = OutputOrientation.LANDSCAPE) =
        DestinationProfile(quality = quality, fps = fps, orientation = orientation)

    @Test fun inactiveDestinationsDoNotInflateEligibleWorkload() {
        val s = WorkloadAggregate.summarizeEligible(listOf(
            WorkloadAggregate.EligibleDestination("live", p(), true),
            WorkloadAggregate.EligibleDestination("idle", p(), false),
            WorkloadAggregate.EligibleDestination("failed", p(), false),
            WorkloadAggregate.EligibleDestination("stopped", p(), false)))
        assertEquals(1, s.destinationCount)
        assertEquals(1, s.groupCount)
        assertEquals(p().effectiveVideoBitrateKbps().toLong(), s.aggregateUplinkKbps)
    }

    @Test fun eligibleReconnectingOutputRemainsConfiguredButNotMeasuredTraffic() {
        val s = WorkloadAggregate.summarizeEligible(listOf(
            WorkloadAggregate.EligibleDestination("live", p(), true),
            WorkloadAggregate.EligibleDestination("reconnecting", p(), true)))
        assertEquals(2, s.destinationCount)
        assertEquals(1, s.groupCount)
        assertEquals(2L * p().effectiveVideoBitrateKbps(), s.aggregateUplinkKbps)
    }

    @Test fun singleDestinationIsOneGroupWithMatchingPixelsAndUplink() {
        val s = WorkloadAggregate.summarize(listOf("yt" to p()))
        assertEquals(1, s.groupCount)
        assertFalse(s.independent)
        assertEquals(1, s.destinationCount)
        // 1440p landscape = 2560x1440, 30 FPS.
        assertEquals(2560L * 1440 * 30, s.aggregateEncodedPixelsPerSecond)
        assertEquals(p().effectiveVideoBitrateKbps().toLong(), s.aggregateUplinkKbps)
    }

    @Test fun sharedEncoderGroupCollapsesPixelsButNotUplink() {
        // Two IDENTICAL destinations share one encoder: encoded pixel rate is paid ONCE,
        // but uplink doubles because each RTMP client uploads independently.
        val s = WorkloadAggregate.summarize(listOf("yt" to p(), "rtmp" to p()))
        assertEquals(1, s.groupCount)
        assertFalse(s.independent)
        assertEquals(2, s.destinationCount)
        assertEquals(2560L * 1440 * 30, s.aggregateEncodedPixelsPerSecond)
        assertEquals(2L * p().effectiveVideoBitrateKbps(), s.aggregateUplinkKbps)
    }

    @Test fun independentGroupsSumPixelsPerGroup() {
        // Different resolutions cannot share an encoder: two groups, each paying its own
        // pixel rate. Uplink is the sum of both destinations' bitrates.
        val s = WorkloadAggregate.summarize(listOf("a" to p("1440p"), "b" to p("720p")))
        assertEquals(2, s.groupCount)
        assertTrue(s.independent)
        // 1440p30 + 720p30 encoded pixel rates.
        assertEquals(2560L * 1440 * 30 + 1280L * 720 * 30, s.aggregateEncodedPixelsPerSecond)
        assertEquals(p("1440p").effectiveVideoBitrateKbps().toLong() + p("720p").effectiveVideoBitrateKbps().toLong(),
            s.aggregateUplinkKbps)
    }

    @Test fun audioOnlyDifferenceStillSharesOneEncoderGroup() {
        // T18 consistency: audio-only differences must not split the video encoder group,
        // so the aggregate pixel rate is still paid once.
        val base = p()
        val s = WorkloadAggregate.summarize(listOf("a" to base, "b" to base.copy(audioBitrateKbps = 192)))
        assertEquals(1, s.groupCount)
        assertEquals(2560L * 1440 * 30, s.aggregateEncodedPixelsPerSecond)
    }

    @Test fun portraitOrientationUsesTransposedDimensions() {
        // Portrait is a genuine transpose: 1440p portrait = 1440x2560.
        val s = WorkloadAggregate.summarize(listOf("a" to p(orientation = OutputOrientation.PORTRAIT)))
        assertEquals(1, s.groupCount)
        assertEquals(1440L * 2560 * 30, s.aggregateEncodedPixelsPerSecond)
    }

    @Test fun nullEntriesAreIgnored() {
        val s = WorkloadAggregate.summarize(listOf("yt" to p(), null to p(), "x" to null))
        assertEquals(1, s.destinationCount)
        assertEquals(1, s.groupCount)
    }

    @Test fun groupRepresentativeMatchesEveryMember() {
        // A shared group's representative must match all members (same picture).
        val s = WorkloadAggregate.summarize(listOf("a" to p(), "b" to p()))
        assertEquals(2, s.groups.first().members.size)
        assertEquals(p(), s.groups.first().representative)
    }
}
