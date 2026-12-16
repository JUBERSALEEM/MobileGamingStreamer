package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.*
import org.junit.Test

class ActiveWorkloadSummaryTest {

    private fun profile(quality: String = "1080p", fps: Int = 60, scaling: ScalingMode = ScalingMode.FIT) =
        DestinationProfile(quality = quality, fps = fps, scaling = scaling)

    private companion object {
        const val NOW = 10_000L
    }

    private fun fresh(id: String, p: DestinationProfile, fps: Int,
                      state: ActiveWorkloadSummary.State = ActiveWorkloadSummary.State.LOCAL_PROGRESS,
                      generation: Long = 1L, atMs: Long = NOW, windowMs: Long = 1000L,
                      configKey: String? = null) =
        ActiveWorkloadSummary.Entry.fresh(id, p, fps, state, generation, atMs, windowMs, configKey)

    @Test fun emptySnapshotHasNoWorkloadAndIsComplete() {
        val s = ActiveWorkloadSummary.summarize(emptyList(), NOW)
        assertEquals(0, s.destinationCount)
        assertEquals(0, s.groupCount)
        assertEquals(0L, s.configuredEncodedPixelsPerSecond)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
        assertTrue(s.isComplete)
        assertEquals(0, s.measuredCount)
    }

    @Test fun identicalProfilesCollapseIntoOneGroupAndPayPixelsOnce() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile()),
            ActiveWorkloadSummary.Entry("b", profile())), NOW)
        assertEquals(1, s.groupCount)
        assertFalse(s.independent)
        val pixels = 1920L * 1080 * 60
        assertEquals(pixels, s.configuredEncodedPixelsPerSecond)
        assertEquals(2, s.destinationCount)
        assertEquals(0, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun incompatibleProfilesRemainIndependentGroups() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile("1080p", 60)),
            ActiveWorkloadSummary.Entry("b", profile("720p", 30))), NOW)
        assertEquals(2, s.groupCount)
        assertTrue(s.independent)
        assertEquals(1920L * 1080 * 60 + 1280L * 720 * 30, s.configuredEncodedPixelsPerSecond)
    }

    @Test fun measuredWorkloadIsOneGroupsRateOnlyWhenEveryGroupIsMeasured() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60, generation = 1L),
            fresh("b", profile(), 60, generation = 1L)), NOW)
        assertEquals(2, s.measuredCount)
        assertEquals(1920L * 1080 * 60, s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun partialMeasurementNeverFabricatesAMeasuredTotal() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60),
            ActiveWorkloadSummary.Entry("b", profile("720p", 60))), NOW)
        assertEquals(1, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
        assertEquals(2, s.destinationCount)
        assertEquals(1, s.unmeasuredCount)
    }

    @Test fun pressureFailureAndObservingNeverCountAsHealthyEvidence() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 42, ActiveWorkloadSummary.State.PRESSURED),
            fresh("b", profile("720p", 30), 30, ActiveWorkloadSummary.State.FAILED)), NOW)
        assertEquals(2, s.measuredCount)           // both have fresh evidence
        assertEquals(0, s.freshHealthyCount)       // no healthy member
        assertEquals(0, s.unmeasuredCount)
        assertEquals(1, s.pressuredCount)
        assertEquals(1, s.failedCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)   // no healthy group can be summed honestly
    }

    @Test fun staleTimestampIsRejectedNotTrusted() {
        val old = fresh("a", profile(), 60, atMs = NOW - 60_000L)
        val s = ActiveWorkloadSummary.summarize(listOf(old), NOW)
        assertEquals(0, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun staleRetiredGenerationIsRejected() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60, generation = 1L)),
            NOW, ActiveWorkloadSummary.DEFAULT_FRESHNESS_MS, mapOf("a" to 2L))
        assertEquals(0, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun profileChangeInvalidatesRecordedConfigKey() {
        // Evidence taken for the OLD profile cannot validate the current one.
        val stale = fresh("a", profile("720p", 30), 30, configKey = "1920x1080@60")
        val s = ActiveWorkloadSummary.summarize(listOf(stale), NOW)
        assertEquals(0, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun retiredEvidenceWithoutWindowIsRejected() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60, windowMs = 0L)), NOW)
        assertEquals(0, s.measuredCount)
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
    }

    @Test fun nullProfilesAndIdsDropOutAndMarkIncomplete() {
        val p = profile()
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", p, 60), ActiveWorkloadSummary.Entry("", p), ActiveWorkloadSummary.Entry("b", null)), NOW)
        assertEquals(1, s.destinationCount)
        assertFalse(s.isComplete)
    }

    @Test fun sessionUpdateMakesJoinLeaveAndProfileChangeExplicit() {
        val session = ActiveWorkloadSummary.Session()
        val p1080 = profile("1080p", 60)
        val p720 = profile("720p", 30)
        val (first, _) = session.update(listOf(fresh("a", p1080, 60)), NOW)
        assertEquals(1, first.destinationCount)
        val (_, join) = session.update(listOf(fresh("a", p1080, 60), fresh("b", p1080, 60)), NOW)
        assertEquals(listOf("b"), join.added)
        val (_, changed) = session.update(listOf(fresh("a", p1080, 30, ActiveWorkloadSummary.State.OBSERVING), fresh("b", p1080, 60)), NOW)
        assertEquals(listOf("a"), changed.stateChanged)
        val (_, profileChange) = session.update(listOf(fresh("a", p720, 30), fresh("b", p1080, 60)), NOW)
        assertEquals(listOf("a"), profileChange.profileChanged)
        val (_, leave) = session.update(listOf(fresh("b", p1080, 60)), NOW)
        assertEquals(listOf("a"), leave.removed)
        val (_, noChange) = session.update(listOf(fresh("b", p1080, 60)), NOW)
        assertTrue(noChange.added.isEmpty() && noChange.removed.isEmpty() &&
            noChange.profileChanged.isEmpty() && noChange.stateChanged.isEmpty())
    }

    @Test fun degradedGroupProducesHonestMeasuredNullAndConfiguredTotals() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("1440p", 60), 0, ActiveWorkloadSummary.State.FAILED),
            fresh("b", profile("1440p", 60), 60, ActiveWorkloadSummary.State.LOCAL_PROGRESS)), NOW)
        // The failed leader invalidates the group's fresh-measurement claim.
        assertNull(s.freshMeasuredEncodedPixelsPerSecond)
        assertEquals(1, s.groupCount)
        assertEquals(1, s.failedCount)
        assertEquals(2560L * 1440 * 60, s.configuredEncodedPixelsPerSecond)
    }

    @Test fun uploadDemandIncludesAudioAndOverheadBeyondVideo() {
        // One 1080p60 destination: video + 128 kbps audio + 10% overhead + 25% margin.
        val s = ActiveWorkloadSummary.summarize(listOf(fresh("a", profile(), 60)), NOW)
        val upload = s.upload
        val video = profile().effectiveVideoBitrateKbps().toLong()
        val audio = 128L
        assertEquals(video, upload.videoKbps)
        assertEquals(audio, upload.audioKbps)
        assertEquals(((video + audio) * 0.10).toLong(), upload.protocolOverheadKbps)
        assertEquals(((video + audio + upload.protocolOverheadKbps) * 0.25).toLong(), upload.safetyMarginKbps)
        assertEquals(video + audio + upload.protocolOverheadKbps + upload.safetyMarginKbps, upload.totalKbps)
    }

    @Test fun sumOfUploadsChargesEveryDestinationNetworkIndependently() {
        val p = profile()
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", p, 60), fresh("b", p, 60)), NOW)
        val single = ActiveWorkloadSummary.UploadDemand.forDestination(p)
        assertEquals(2L * single.totalKbps, s.upload.totalKbps)
        assertEquals(2L * single.videoKbps, s.upload.videoKbps)
        assertEquals(2L * single.audioKbps, s.upload.audioKbps)
    }

    @Test fun groupJoinAddsZeroEncoderPixels() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60), fresh("b", profile(), 60)), NOW)
        val proposed = profile()
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(s, proposed)
        assertFalse(incremental.requiresNewEncoder)
        assertEquals(0L, incremental.incrementalPixelsPerSecond)
        assertEquals(s.groups.first().id, incremental.matchedGroupId)
    }

    @Test fun newProfileStartsNewEncoderGroupAndChargesPixels() {
        val s = ActiveWorkloadSummary.summarize(listOf(fresh("a", profile(), 60)), NOW)
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(s, profile("720p", 30))
        assertTrue(incremental.requiresNewEncoder)
        assertEquals(1280L * 720 * 30, incremental.incrementalPixelsPerSecond)
        assertNull(incremental.matchedGroupId)
    }

    @Test fun sharedGroupDoesNotDoubleCountMemberPixelWork() {
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60), fresh("b", profile("1080p", 60), 60), fresh("c", profile("1080p", 60), 60)), NOW)
        assertEquals(1, s.groupCount)
        assertEquals(1920L * 1080 * 60, s.configuredEncodedPixelsPerSecond)
        assertEquals(1, s.groups.size)
        assertEquals(listOf("a", "b", "c"), s.groups.first().members)
    }
}
