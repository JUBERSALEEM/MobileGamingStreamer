package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderWorkloadAdmissionTest {
    private fun request(id: String, width: Int = 2560, height: Int = 1440, fps: Int = 60, name: String = "") =
        EncoderWorkloadAdmission.Request(id, width, height, fps, 12_000_000, name)
    private fun encoder(name: String, count: Int?, supports: (EncoderWorkloadAdmission.Request) -> Boolean?) =
        EncoderWorkloadAdmission.Encoder(name, count, EncoderWorkloadAdmission.Query(supports))

    @Test fun single2k60UsesHardwareEvidenceNotModelNames() {
        val result = EncoderWorkloadAdmission.evaluate(listOf(request("a")), listOf(encoder("hw", 1) { true }), 0)
        assertTrue(result.admitted)
        assertEquals("hw", result.assignments["a"])
        assertNull(result.performancePointsCovered)
        assertTrue(result.reason.contains("soak"))
    }
    @Test fun unreadableEvidenceRefusesSafelyWithoutClaimingUnsupported() {
        val requests = listOf(request("a"))
        val unknown = EncoderWorkloadAdmission.evaluate(requests, listOf(encoder("hw", 1) { null }), 0)
        assertFalse(unknown.admitted)
        assertEquals(EncoderWorkloadAdmission.Verdict.UNKNOWN, unknown.verdict)
        assertTrue(unknown.reason.contains("unreadable"))
        val incomplete = EncoderWorkloadAdmission.evaluate(requests, emptyList(), 0, enumerationComplete = false)
        assertEquals(EncoderWorkloadAdmission.Verdict.UNKNOWN, incomplete.verdict)
        val declined = EncoderWorkloadAdmission.evaluate(requests, listOf(encoder("hw", 1) { false }), 0)
        assertEquals(EncoderWorkloadAdmission.Verdict.UNSUPPORTED, declined.verdict)
        val supported = EncoderWorkloadAdmission.evaluate(requests, listOf(encoder("hw", 1) { true }), 0, enumerationComplete = false)
        assertTrue(supported.admitted)
        assertEquals(EncoderWorkloadAdmission.Verdict.ADVERTISED_ASSIGNMENT, supported.verdict)
    }
    @Test fun unresolvedCandidateCannotTurnJointAssignmentFailureIntoUnsupported() {
        val requests = listOf(request("a"), request("b"))
        val known = encoder("one", 1) { true }
        val unreadable = encoder("other", 2) { null }
        val result = EncoderWorkloadAdmission.evaluate(requests, listOf(known, unreadable), 0)
        assertFalse(result.admitted)
        assertEquals(EncoderWorkloadAdmission.Verdict.UNKNOWN, result.verdict)
    }
    @Test fun thrownQueriesRemainUnknownAndOptionalPointFailureDoesNotCrash() {
        val broken = encoder("broken", 1) { throw IllegalStateException() }
        assertEquals(EncoderWorkloadAdmission.Verdict.UNKNOWN,
            EncoderWorkloadAdmission.evaluate(listOf(request("a")), listOf(broken), 0).verdict)
        val pointsBroken = encoder("hw", 1) { true }.copy(performancePoint = EncoderWorkloadAdmission.Query { throw IllegalStateException() })
        val result = EncoderWorkloadAdmission.evaluate(listOf(request("a")), listOf(pointsBroken), 0)
        assertTrue(result.admitted)
        assertNull(result.performancePointsCovered)
    }
    @Test fun cannotAssignTwoInstancesToAOneInstanceCodec() {
        val result = EncoderWorkloadAdmission.evaluate(listOf(request("a"), request("b", 1440, 2560)),
            listOf(encoder("hw", 1) { true }), 0)
        assertFalse(result.admitted)
        assertTrue(result.assignments.isEmpty())
    }
    @Test fun jointSearchDoesNotGreedilyConsumeTheOnlyPortraitEncoder() {
        val result = EncoderWorkloadAdmission.evaluate(listOf(request("land"), request("portrait", 1440, 2560)),
            listOf(encoder("both", 1) { true }, encoder("landOnly", 1) { it.width > it.height }), 0)
        assertTrue(result.admitted)
        assertEquals("both", result.assignments["portrait"])
        assertEquals("landOnly", result.assignments["land"])
    }
    @Test fun explicitEncoderAndUnknownConfigurationAreNotSilentlySubstituted() {
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a", name = "missing")),
            listOf(encoder("hw", 2) { true }), null).admitted)
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a")),
            listOf(encoder("hw", 2) { null }), null).admitted)
    }
    @Test fun unknownInstanceCountIsAnAttemptNotASustainabilityClaimAndPointsAreAdvisory() {
        val e = encoder("hw", null) { true }.copy(performancePoint = EncoderWorkloadAdmission.Query { false })
        val result = EncoderWorkloadAdmission.evaluate(listOf(request("a"), request("b")), listOf(e), 0)
        assertTrue(result.admitted)
        assertEquals(false, result.performancePointsCovered)
        assertTrue(result.reason.contains("requires an on-device soak"))
    }
    @Test fun codecAliasesShareTheSameInstanceBudget() {
        val canonical = encoder("hw", 1) { true }.copy(capacityKey = "physical-hw")
        val alias = canonical.copy(name = "hw-alias", maxInstances = 8)
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a"), request("b")),
            listOf(canonical, alias), 0).admitted)
    }
    @Test fun criticalThermalDuplicateIdentityAndInvalidRequestsRefuseBeforeAllocation() {
        val e = listOf(encoder("hw", 8) { true })
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a")), e, 4).admitted)
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a"), request("a")), e, 0).admitted)
        assertFalse(EncoderWorkloadAdmission.evaluate(listOf(request("a", fps = 0)), e, 0).admitted)
    }
}
