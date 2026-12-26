package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class AdmissionDecisionTest {

    private companion object {
        const val NOW = 10_000L
    }

    private fun profile(quality: String = "1080p", fps: Int = 60) =
        DestinationProfile(quality = quality, fps = fps)

    private fun fresh(id: String, p: DestinationProfile, fps: Int,
                      state: ActiveWorkloadSummary.State = ActiveWorkloadSummary.State.LOCAL_PROGRESS,
                      generation: Long = 1L, atMs: Long = NOW, windowMs: Long = 1000L,
                      configKey: String? = null) =
        ActiveWorkloadSummary.Entry.fresh(id, p, fps, state, generation, atMs, windowMs, configKey)

    private fun verifiedSession(): ActiveWorkloadSummary.Summary =
        ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("1080p", 60), 60),
            fresh("b", profile("1080p", 60), 60)), NOW)

    private fun unmeasuredSession(): ActiveWorkloadSummary.Summary =
        ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile("1080p", 60))), NOW)

    @Test fun invalidProfileIsUnsupported() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("4320p", 60))
        assertEquals(AdmissionDecision.Verdict.UNSUPPORTED, d.verdict)
        assertNull(d.suggested)
    }

    @Test fun unsafeSafetyRefusesBeforeAnyOtherJudgment() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile(),
            AdmissionDecision.Capacity(safety = AdmissionDecision.SafetyState.UNSAFE))
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.THERMAL_MEMORY, d.limitingResource)
        assertNull(d.suggested)
    }

    @Test fun freshSessionIsVerifiedAndGroupJoinAddsZeroPixels() {
        // The existing pair shares one group; the proposed identical destination repeats
        // the group, so it adds ZERO encoder pixels — not another copy of the encode cost.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(
                encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, d.verdict)
        assertNull(d.suggested)
        assertEquals(1920L * 1080 * 60, d.projection!!.encoderPixelsPerSecond)
        assertEquals(1, d.projection!!.groupCount)
        assertTrue(d.alternativeFits || d.suggested == null)
    }

    @Test fun unknownSafetyIsHonestlyUnverifiedEvenWhenEverythingFits() {
        // UNKNOWN safety can never produce ADMITTED_VERIFIED.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, d.verdict)
        assertEquals(AdmissionDecision.SafetyState.UNKNOWN, d.safety)
        assertTrue(d.reason.contains("UNKNOWN"))
        assertFalse(d.reason.contains("Verified locally"))
    }

    @Test fun constrainedSafetyIsAlsoNeverVerified() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.CONSTRAINED))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, d.verdict)
        assertEquals(AdmissionDecision.SafetyState.CONSTRAINED, d.safety)
    }

    @Test fun pressuredObservingOrStaleEvidenceIsNeverVerified() {
        val pressured = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("1080p", 60), 42, ActiveWorkloadSummary.State.PRESSURED),
            fresh("b", profile("1080p", 60), 60)), NOW)
        val dPre = AdmissionDecision.evaluate(pressured, profile(),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, dPre.verdict)

        val stale = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("1080p", 60), 60, atMs = NOW - 60_000L)), NOW)
        val dStale = AdmissionDecision.evaluate(stale, profile(),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, dStale.verdict)

        val observing = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("1080p", 60), 60, ActiveWorkloadSummary.State.OBSERVING)), NOW)
        val dObs = AdmissionDecision.evaluate(observing, profile(),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, dObs.verdict)
    }

    @Test fun unmeasuredSessionIsEligibleButNeverVerified() {
        val d = AdmissionDecision.evaluate(unmeasuredSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, d.verdict)
        assertTrue(d.reason.contains("unmeasured"))
        assertNull(d.suggested)
    }

    @Test fun fullAdmissionCountsConservativelyWithoutMeasurement() {
        // Unmeasured 1080p60: the conservative projection uses the configured pixel rate,
        // not zero — a null measurement is never cost-zero. The proposed 1080p60 joins the
        // existing group, adding zero new pixels (124M configured > 60M budget → no honest fit).
        val d = AdmissionDecision.evaluate(unmeasuredSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 60_000_000L))
        assertNotEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, d.verdict)
        assertEquals(1920L * 1080 * 60, d.projection!!.encoderPixelsPerSecond)
    }

    @Test fun encoderPixelsOverBudgetSuggestsLowerResolution() {
        // Existing 1080p60 group measured (124M px/s); proposed adds a NEW independent 1080p60.
        val proposed = profile("1440p", 60)   // different rung → a new group
        val d = AdmissionDecision.evaluate(verifiedSession(), proposed,
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 200_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.ENCODER_PIXELS, d.limitingResource)
        assertNotNull(d.suggested)
        assertEquals("1080p", d.suggested!!.quality)
        assertEquals(60, d.suggested!!.fps)
        assertTrue(d.alternativeFits)
        assertTrue(d.reason.contains("not an automatic lowering"))
    }

    @Test fun uplinkOverBudgetSuggestsASmallerTransmission() {
        // 2x 1080p60 in one group; the proposed 1080p60 joins the group but the total uplink
        // (44350 existing + 22175 proposed) exceeds a 60_000 kbps budget.
        // A 1080p30 suggestion (~13925 kbps) fits: 44350 + 13925 = 58275 <= 60000.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(uplinkKbps = 60_000,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.UPLOAD, d.limitingResource)
        assertNotNull(d.suggested)
        assertTrue(d.alternativeFits)
    }

    @Test fun groupCountOverBudgetSuggestsJoiningExistingGroup() {
        // Existing: one shared 1080p group (2 members). Proposed: 720p30 → cannot join, would make 2 groups.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("720p", 30),
            AdmissionDecision.Capacity(maxGroups = 1,
                encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.GROUP_COUNT, d.limitingResource)
        assertNotNull(d.suggested)
        // The join candidate is the existing group's representative profile (shared encoder).
        assertEquals("1080p", d.suggested!!.quality)
        assertEquals(60, d.suggested!!.fps)
        assertTrue(d.alternativeFits)
    }

    @Test fun noLowerRungRefusesHonestly() {
        // A 1440p60 proposal is a new independent group: no candidate fits the tight budget.
        val session = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile("720p", 30), 30)), NOW)
        val d = AdmissionDecision.evaluate(session, profile("1440p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 40_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.ENCODER_PIXELS, d.limitingResource)
        assertNull(d.suggested)
    }

    @Test fun thermalOrMemoryNotSafeRefusesRegardlessOfCapacity() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile(),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                uplinkKbps = 100_000, safety = AdmissionDecision.SafetyState.UNSAFE))
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, d.verdict)
        assertNull(d.suggested)
    }

    @Test fun savedProfileIsNeverMutatedByAdmission() {
        val saved = profile("1440p", 60)
        val d = AdmissionDecision.evaluate(verifiedSession(), saved,
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 200_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals("1440p", saved.quality)
        assertEquals(60, saved.fps)
        assertTrue(d.reason.contains("unchanged"))
    }

    @Test fun suggestionNeverClaimsToSolveWrongConstraint() {
        // UPLOAD-limited: the suggestion must fit only the constraint it solves.
        // Budget 60_000: 2x 1080p60 existing (44350 kbps) + a lower-fps suggestion
        // (~13925 kbps) = 58275 <= 60000.
        val budget = 60_000L
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(uplinkKbps = budget, safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals(AdmissionDecision.LimitingResource.UPLOAD, d.limitingResource)
        val alt = d.suggested!!
        val altUpload = ActiveWorkloadSummary.UploadDemand.forDestination(alt).totalKbps
        // The suggestion must fit the uplink budget, not just the pixel budget.
        val existing = verifiedSession()
        assertTrue(existing.upload.totalKbps + altUpload <= budget)
    }

    @Test fun unmeasuredDegradedSessionNeverBecomesVerified() {
        // PRESSURED member + unmeasured sibling: not every group is fresh, not every member healthy.
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", profile(), 60, ActiveWorkloadSummary.State.PRESSURED),
            ActiveWorkloadSummary.Entry("b", profile())), NOW)
        val d = AdmissionDecision.evaluate(s, profile(),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, d.verdict)
        assertNotEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, d.verdict)
    }
}
