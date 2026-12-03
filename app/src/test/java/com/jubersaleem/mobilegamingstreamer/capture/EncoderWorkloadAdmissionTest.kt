package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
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
