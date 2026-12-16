package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class AdmissionDecisionTest {

    private fun profile(quality: String = "1080p", fps: Int = 60) =
        DestinationProfile(quality = quality, fps = fps)

    private fun verifiedSession(): ActiveWorkloadSummary.Summary =
        ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile("1080p", 60),
                ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
            ActiveWorkloadSummary.Entry("b", profile("1080p", 60),
                ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))

    private fun unmeasuredSession(): ActiveWorkloadSummary.Summary =
        ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile("1080p", 60),
                ActiveWorkloadSummary.State.UNKNOWN)))

    @Test fun thermalUnsafeIsTemporarilyRefusedBeforeAnyOtherJudgment() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile(), AdmissionDecision.Capacity(thermalMemorySafe = false))
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, d.verdict)
        assertNull(d.suggested)
    }

    @Test fun invalidProfileIsUnsupported() {
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("4320p", 60))
        assertEquals(AdmissionDecision.Verdict.UNSUPPORTED, d.verdict)
    }

    @Test fun fullyMeasuredSessionWithinCapacityIsEligibleVerified() {
        // One group shared by 2 destinations pays one pixel rate (~124M px/s);
        // adding a second independent 1080p60 pays ~124M more: 248M total.
        // Budget 400M fits.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, d.verdict)
        assertNull(d.suggested)
    }

    @Test fun fullyMeasuredSessionBeyondCapacitySuggests30fpsInstead() {
        // Existing group pays ~124M px/s (shared); a new independent 1080p60 adds
        // another ~124M: 248M projected, exceeding a 200M budget.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 200_000_000L))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        val suggested = d.suggested
        assertNotNull(suggested)
        assertEquals(30, suggested!!.fps)
        assertEquals("1080p", suggested.quality)
        assertTrue(d.reason.contains("not an automatic lowering"))
    }

    @Test fun fullyMeasuredSessionBeyondCapacityWithNoLowerRungRefusesTemporarily() {
        // 720p30 carries the minimum rung: no fps-first (30) and no lower quality.
        val session = ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", profile("720p", 30),
                ActiveWorkloadSummary.State.LOCAL_PROGRESS, 30)))
        val d = AdmissionDecision.evaluate(session, profile("720p", 30),
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 40_000_000L))
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, d.verdict)
    }

    @Test fun uplinkExceededTriggersConservativeAlternativeEvenWithPlentyOfPixels() {
        // 2x 1080p60 measured at 6000 kbps each = 12000 kbps; proposed adds 6000 = 18000; budget 15000.
        val d = AdmissionDecision.evaluate(verifiedSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(uplinkKbps = 15_000))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
    }

    @Test fun unmeasuredSessionIsEligibleButNeverVerified() {
        val d = AdmissionDecision.evaluate(unmeasuredSession(), profile("1080p", 60))
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, d.verdict)
        assertTrue(d.reason.contains("unmeasured"))
        assertNull(d.suggested)
    }

    @Test fun unmeasuredSessionBeyondUplinkBudgetSuggestsConservativeAlternative() {
        val d = AdmissionDecision.evaluate(unmeasuredSession(), profile("1080p", 60),
            AdmissionDecision.Capacity(uplinkKbps = 1_000))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertNotNull(d.suggested)
    }

    @Test fun conservativeAlternativeFpsFirstThenResolution() {
        val from60 = AdmissionDecision.conservativeAlternative(profile("1080p", 60))
        assertNotNull(from60); assertEquals(30, from60!!.fps); assertEquals("1080p", from60.quality)
        val from30 = AdmissionDecision.conservativeAlternative(profile("1080p", 30))
        assertNotNull(from30); assertEquals("720p", from30!!.quality); assertEquals(30, from30.fps)
        val fromMin = AdmissionDecision.conservativeAlternative(profile("720p", 30))
        assertNull(fromMin)
    }

    @Test fun savedProfileNeverSilentlyChanged() {
        val saved = profile("1440p", 60)
        val d = AdmissionDecision.evaluate(verifiedSession(), saved,
            AdmissionDecision.Capacity(encodedPixelsPerSecond = 100_000_000L))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, d.verdict)
        assertEquals(saved, saved)
        assertTrue(d.reason.contains("unchanged"))
    }
}
