package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class EncoderCapabilityProbeSnapshotTest {
    private fun evidence(answer: Boolean?) = DeviceEncoderEvidence(true,
        listOf(AvcEncoderFacts("hardware", SizeRateQuery { _, _, _ -> answer }, 1)))
    @Test fun explicitlyRefreshedEvidenceDoesNotReuseOldProbeResults() {
        val key = VideoCapabilityGate.key("1080p", 30)
        assertEquals(CapabilityState.UNKNOWN, EncoderCapabilityProbe.probeStates(false, DeviceEncoderEvidence(false, emptyList())).getValue(key))
        assertEquals(CapabilityState.SUPPORTED, EncoderCapabilityProbe.probeStates(false, evidence(true)).getValue(key))
        assertEquals(CapabilityState.UNSUPPORTED, EncoderCapabilityProbe.probeStates(false, evidence(false)).getValue(key))
        assertEquals(CapabilityState.UNKNOWN, EncoderCapabilityProbe.probeStates(false, evidence(null)).getValue(key))
    }
    @Test fun incompleteEnumerationNeverClaimsAnAbsentConfigurationIsUnsupported() {
        val key = VideoCapabilityGate.key("720p", 60)
        val partial = DeviceEncoderEvidence(true, listOf(AvcEncoderFacts("hardware", SizeRateQuery { _, _, _ -> false }, 1)), true)
        assertEquals(CapabilityState.UNKNOWN, EncoderCapabilityProbe.probeStates(true, partial).getValue(key))
    }
}
