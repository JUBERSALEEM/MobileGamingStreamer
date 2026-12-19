package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class StartupUploadCapacityPolicyTest {
    private fun sample(bps: Int, response: Int = 204): StartupUploadCapacityPolicy.Sample {
        val elapsed = (StartupUploadCapacityPolicy.BYTES_PER_SAMPLE.toLong() * 8_000L / bps).coerceAtLeast(1L)
        return StartupUploadCapacityPolicy.Sample(
            StartupUploadCapacityPolicy.BYTES_PER_SAMPLE, elapsed, response)
    }

    @Test fun acceptsTwoCompleteSamplesAndUsesTheSlowerRate() {
        val evidence = StartupUploadCapacityPolicy.measured(
            samples = listOf(sample(8_192_000), sample(4_096_000)),
            networkIdentity = 11L,
            validated = true,
            unmetered = true,
            sameNetwork = true,
            nowElapsedMs = 10_000L
        )

        assertEquals(StartupUploadCapacityPolicy.State.MEASURED, evidence.state)
        assertEquals(4_096_000, evidence.lowerSampleBps)
        assertEquals(StartupUploadCapacityPolicy.MAX_TOTAL_BYTES, evidence.bytesSent)
        assertEquals(2, evidence.sampleCount)
        assertEquals(4_096_000, StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 10_001L))
    }

    @Test fun neverUsesAnEstimateAfterNetworkSwitchOrFreshnessExpiry() {
        val evidence = StartupUploadCapacityPolicy.measured(
            listOf(sample(5_000_000), sample(4_000_000)), 11L, true, true, true, 10_000L)
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 12L, 10_001L))
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L,
            10_000L + StartupUploadCapacityPolicy.MAX_AGE_MS + 1L))
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 9_999L))
    }

    @Test fun meteredOrUnvalidatedNetworksDoNotProduceUploadEvidence() {
        val samples = listOf(sample(5_000_000), sample(4_000_000))
        val metered = StartupUploadCapacityPolicy.measured(samples, 11L, true, false, true, 10_000L)
        val unvalidated = StartupUploadCapacityPolicy.measured(samples, 11L, false, true, true, 10_000L)

        assertEquals(StartupUploadCapacityPolicy.State.SKIPPED_METERED, metered.state)
        assertEquals(StartupUploadCapacityPolicy.State.UNVALIDATED, unvalidated.state)
        assertNull(metered.lowerSampleBps)
        assertNull(unvalidated.lowerSampleBps)
        assertTrue(StartupUploadCapacityPolicy.describe(metered, 11L, 10_001L).contains("no test bytes were sent"))
    }

    @Test fun networkChangeDuringProbeDiscardsAllSamples() {
        val evidence = StartupUploadCapacityPolicy.measured(
            listOf(sample(5_000_000), sample(4_000_000)), 11L, true, true, false, 10_000L)

        assertEquals(StartupUploadCapacityPolicy.State.NETWORK_CHANGED, evidence.state)
        assertNull(evidence.lowerSampleBps)
        assertTrue(StartupUploadCapacityPolicy.describe(evidence, 11L, 10_001L).contains("result discarded"))
    }

    @Test fun incompleteTimeoutAndRejectedResponsesRemainUnknown() {
        val timeout = StartupUploadCapacityPolicy.measured(
            listOf(sample(5_000_000), StartupUploadCapacityPolicy.Sample(
                StartupUploadCapacityPolicy.BYTES_PER_SAMPLE, StartupUploadCapacityPolicy.MAX_SAMPLE_ELAPSED_MS + 1L, 200)),
            11L, true, true, true, 10_000L)
        val partial = StartupUploadCapacityPolicy.measured(
            listOf(StartupUploadCapacityPolicy.Sample(1_024, 100L, 200), sample(4_000_000)),
            11L, true, true, true, 10_000L)
        val rejected = StartupUploadCapacityPolicy.measured(
            listOf(sample(5_000_000), sample(4_000_000, response = 503)),
            11L, true, true, true, 10_000L)

        assertEquals(StartupUploadCapacityPolicy.State.TIMED_OUT, timeout.state)
        assertEquals(StartupUploadCapacityPolicy.State.FAILED, partial.state)
        assertEquals(StartupUploadCapacityPolicy.State.FAILED, rejected.state)
        assertNull(timeout.lowerSampleBps)
        assertNull(partial.lowerSampleBps)
        assertNull(rejected.lowerSampleBps)
    }

    @Test fun payloadAndSampleBoundsAreEnforcedByThePurePolicy() {
        val tooMuch = listOf(
            StartupUploadCapacityPolicy.Sample(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE + 1, 100L, 200),
            sample(4_000_000)
        )
        val evidence = StartupUploadCapacityPolicy.measured(tooMuch, 11L, true, true, true, 10_000L)

        assertEquals(StartupUploadCapacityPolicy.State.FAILED, evidence.state)
        assertNull(evidence.lowerSampleBps)
        assertTrue(evidence.bytesSent <= StartupUploadCapacityPolicy.MAX_TOTAL_BYTES)
        assertEquals(262_144, StartupUploadCapacityPolicy.MAX_TOTAL_BYTES)
    }

    @Test fun unknownFallbackCopyNeverCallsPolicyTargetAThroughputMeasurement() {
        val note = StartupUploadCapacityPolicy.describe(
            StartupUploadCapacityPolicy.unknown(), activeNetworkIdentity = null, nowElapsedMs = 10_000L)

        assertTrue(note.contains("capacity UNKNOWN"))
        assertTrue(note.contains("not a measurement or guarantee"))
        assertFalse(note.contains("Mbps to the test endpoint"))
    }
}
