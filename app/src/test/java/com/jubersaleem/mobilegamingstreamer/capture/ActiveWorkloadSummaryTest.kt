package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class ActiveWorkloadSummaryTest {

    private fun profile(quality: String = "1080p", fps: Int = 60, scaling: com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FIT) =
        DestinationProfile(quality = quality, fps = fps, scaling = scaling)

    private fun entry(id: String, p: DestinationProfile,
                     state: ActiveWorkloadSummary.State = ActiveWorkloadSummary.State.UNKNOWN,
                     fps: Int? = null, failure: String? = null) =
        ActiveWorkloadSummary.Entry(id, p, state, fps, failure)

    @Test fun emptySnapshotHasNoWorkloadAndIsComplete() {
        val s = ActiveWorkloadSummary.summarize(emptyList())
        assertEquals(0, s.destinationCount)
        assertEquals(0, s.groupCount)
        assertEquals(0L, s.configuredEncodedPixelsPerSecond)
        assertNull(s.measuredEncodedPixelsPerSecond)
        assertTrue(s.isComplete)
        assertEquals(0, s.measuredCount)
    }

    @Test fun identicalProfilesCollapseIntoOneGroupAndPayOnce() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile()), entry("b", profile())))
        assertEquals(1, s.groupCount)
        assertFalse(s.independent)
        val pixels = 1920L * 1080 * 60
        assertEquals(pixels, s.configuredEncodedPixelsPerSecond)
        assertEquals(2, s.destinationCount)
        assertEquals(0, s.measuredCount)
        assertNull(s.measuredEncodedPixelsPerSecond)
    }

    @Test fun incompatibleProfilesRemainIndependentGroups() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile("1080p", 60)),
            entry("b", profile("720p", 30))))
        assertEquals(2, s.groupCount)
        assertTrue(s.independent)
        assertEquals(1920L * 1080 * 60 + 1280L * 720 * 30, s.configuredEncodedPixelsPerSecond)
    }

    @Test fun measuredWorkloadIsARealSumOnlyWhenEveryGroupIsMeasured() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile("1080p", 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
            entry("b", profile("1080p", 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
        assertEquals(2, s.measuredCount)
        assertEquals(1920L * 1080 * 60, s.measuredEncodedPixelsPerSecond)
    }

    @Test fun partialMeasurementNeverFabricatesAMeasuredTotal() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile("1080p", 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
            entry("b", profile("720p", 60))))
        assertEquals(1, s.measuredCount)
        assertNull(s.measuredEncodedPixelsPerSecond)
        assertEquals(2, s.destinationCount)
        assertEquals(1, s.unmeasuredCount)
    }

    @Test fun pressureAndFailureCountAsDegradedButStayAccounted() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile("1080p", 60), ActiveWorkloadSummary.State.PRESSURED, 42),
            entry("b", profile("720p", 30), ActiveWorkloadSummary.State.FAILED, null)))
        assertEquals(2, s.degradedCount)
        // PRESSURED is measured; FAILED is not (it has no live FPS).
        assertEquals(1, s.measuredCount)
    }

    @Test fun nullProfilesAndIdsDropOutAndMarkIncomplete() {
        val p = profile()
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", p), ActiveWorkloadSummary.Entry("", p), ActiveWorkloadSummary.Entry("b", null)))
        assertEquals(1, s.destinationCount)
        assertFalse(s.isComplete)
    }

    @Test fun sessionUpdateMakesJoinLeaveAndProfileChangeExplicit() {
        val session = ActiveWorkloadSummary.Session()
        val p1080 = profile("1080p", 60)
        val p720 = profile("720p", 30)
        val (first, _) = session.update(listOf(entry("a", p1080, ActiveWorkloadSummary.State.OBSERVING, 60)))
        assertEquals(1, first.destinationCount)
        val (_, join) = session.update(listOf(
            entry("a", p1080, ActiveWorkloadSummary.State.OBSERVING, 60),
            entry("b", p1080, ActiveWorkloadSummary.State.UNKNOWN)))
        assertEquals(listOf("b"), join.added)
        val (_, changed) = session.update(listOf(
            entry("a", p1080, ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
            entry("b", p1080, ActiveWorkloadSummary.State.UNKNOWN)))
        assertEquals(listOf("a"), changed.stateChanged)
        val (_, profileChange) = session.update(listOf(
            entry("a", p720, ActiveWorkloadSummary.State.LOCAL_PROGRESS, 30),
            entry("b", p1080, ActiveWorkloadSummary.State.UNKNOWN)))
        assertEquals(listOf("a"), profileChange.profileChanged)
        val (_, leave) = session.update(listOf(
            entry("b", p1080, ActiveWorkloadSummary.State.UNKNOWN)))
        assertEquals(listOf("a"), leave.removed)
        val (_, noChange) = session.update(listOf(
            entry("b", p1080, ActiveWorkloadSummary.State.UNKNOWN)))
        assertTrue(noChange.added.isEmpty() && noChange.removed.isEmpty() &&
            noChange.profileChanged.isEmpty() && noChange.stateChanged.isEmpty())
    }

    @Test fun degradedGroupProducesHonestMeasuredNullAndConfiguredTotals() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            entry("a", profile("1440p", 60), ActiveWorkloadSummary.State.FAILED, null),
            entry("b", profile("1440p", 60), ActiveWorkloadSummary.State.UNKNOWN)))
        assertNull(s.measuredEncodedPixelsPerSecond)
        assertEquals(1, s.groupCount)
        assertTrue(s.groups.first().unmeasured)
        assertEquals(1, s.degradedCount)
        assertEquals(2560L * 1440 * 60, s.configuredEncodedPixelsPerSecond)
    }
}
