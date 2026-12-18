package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class SessionAdmissionTest {

    private fun profile(quality: String = "1080p", fps: Int = 60) =
        DestinationProfile(quality = quality, fps = fps)

    @Test fun validBatchIsAdmittedUnverifiedWithHonestAggregates() {
        val destinations = listOf("a" to profile(), "b" to profile())
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 0)
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, decision.verdict)
        assertEquals(1, decision.groupCount)
        assertEquals(1920L * 1080 * 60, decision.workloadPixelsPerSecond)
        val single = ActiveWorkloadSummary.UploadDemand.forDestination(profile()).totalKbps
        assertEquals(2L * single, decision.uploadKbps)
        assertTrue(decision.reason.contains("nothing verified"))
        assertTrue(decision.reason.contains("no runtime evidence"))
    }

    @Test fun unsupportedProfileIsRefusedWithNamedDestination() {
        val destinations = listOf("good" to profile(), "bad" to profile("4320p"))
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 0)
        assertEquals(AdmissionDecision.Verdict.UNSUPPORTED, decision.verdict)
        assertEquals(listOf("bad"), decision.invalidIds)
        assertTrue(decision.reason.contains("bad"))
    }

    @Test fun unsafeThermalStatusRefusesBeforeAnyOtherJudgment() {
        val destinations = listOf("a" to profile(), "b" to profile("720p", 30))
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 6)
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, decision.verdict)
        assertEquals(AdmissionDecision.LimitingResource.THERMAL_MEMORY, decision.limitingResource)
        assertEquals(listOf("a", "b"), decision.safetyBlockingIds)
        assertTrue(decision.reason.contains("UNSAFE"))
    }

    @Test fun unknownThermalStatusIsHonestlyUnknownNotSafe() {
        val decision = SessionAdmission.evaluate(listOf("a" to profile()), thermalStatus = null)
        assertEquals(AdmissionDecision.SafetyState.UNKNOWN, decision.deviceSafety)
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, decision.verdict)
    }

    @Test fun conservativeBudgetBreachIsReportedNotAutoLowered() {
        // Batch exceeds the configured budget: nothing is lowered yet.
        val decision = SessionAdmission.evaluate(
            listOf("a" to profile(), "b" to profile()),
            thermalStatus = 0,
            capacity = SessionAdmission.CapacityContext(encodedPixelsPerSecond = 50_000_000L))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, decision.verdict)
        assertEquals(AdmissionDecision.LimitingResource.ENCODER_PIXELS, decision.limitingResource)
        assertTrue(decision.reason.contains("nothing is lowered yet"))
    }

    @Test fun maxGroupsBreachIsReported() {
        val destinations = listOf("a" to profile("1080p", 60), "b" to profile("720p", 30))
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 0,
            capacity = SessionAdmission.CapacityContext(maxGroups = 1))
        assertEquals(AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE, decision.verdict)
        assertEquals(AdmissionDecision.LimitingResource.GROUP_COUNT, decision.limitingResource)
    }

    @Test fun compatibleDestinationsProjectOneGroupNotTwo() {
        val destinations = listOf(
            "a" to profile("1080p", 60),
            "b" to profile("1080p", 60),
            "c" to profile("1080p", 60))
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 0)
        assertEquals(1, decision.groupCount)
        assertEquals(1920L * 1080 * 60, decision.workloadPixelsPerSecond)
    }

    @Test fun admissionGroupsUseThePerDestinationKeyframeConfiguration() {
        val destinations = listOf("a" to profile("1080p", 30), "b" to profile("1080p", 30))
        val decision = SessionAdmission.evaluate(
            destinations,
            thermalStatus = 0,
            iframeSecondsByDestination = mapOf("a" to 1, "b" to 3)
        )

        assertEquals(2, decision.groupCount)
        assertEquals(2L * 1920 * 1080 * 30, decision.workloadPixelsPerSecond)
    }

    @Test fun uploadProjectionChargesEveryDestinationIndependently() {
        val destinations = listOf("a" to profile(), "b" to profile())
        val decision = SessionAdmission.evaluate(destinations, thermalStatus = 0)
        val single = ActiveWorkloadSummary.UploadDemand.forDestination(profile())
        assertEquals(2L * single.totalKbps, decision.uploadKbps)
        // and it must be strictly more than the bare video sum — audio/overhead/margin included
        assertTrue(decision.uploadKbps > 2L * single.videoKbps)
    }

    @Test fun safetyMappingDistinguishesCriticalAndModerate() {
        assertEquals(AdmissionDecision.SafetyState.SAFE, SessionAdmission.safetyFrom(0))
        assertEquals(AdmissionDecision.SafetyState.CONSTRAINED, SessionAdmission.safetyFrom(2))
        assertEquals(AdmissionDecision.SafetyState.CONSTRAINED, SessionAdmission.safetyFrom(3))
        assertEquals(AdmissionDecision.SafetyState.UNSAFE, SessionAdmission.safetyFrom(4))
        assertEquals(AdmissionDecision.SafetyState.UNSAFE, SessionAdmission.safetyFrom(6))
        assertEquals(AdmissionDecision.SafetyState.UNKNOWN, SessionAdmission.safetyFrom(null))
    }
}
