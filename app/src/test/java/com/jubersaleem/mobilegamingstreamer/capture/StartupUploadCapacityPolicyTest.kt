package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupUploadCapacityPolicyTest {
    private fun sample(bps: Int, response: Int = 204): StartupUploadCapacityPolicy.Sample {
        val elapsed = (StartupUploadCapacityPolicy.BYTES_PER_SAMPLE.toLong() * 8_000L / bps).coerceAtLeast(1L)
        return StartupUploadCapacityPolicy.Sample(
            StartupUploadCapacityPolicy.BYTES_PER_SAMPLE, elapsed, response)
    }

    private fun measured(
        samples: List<StartupUploadCapacityPolicy.Sample> = listOf(sample(8_192_000), sample(4_096_000)),
        identity: Long? = 11L,
        generation: Long? = 5L,
        currentGeneration: Long? = generation,
        validated: Boolean = true,
        sameNetwork: Boolean = true,
        metered: Boolean? = true,
        transport: String? = "CELLULAR",
        now: Long = 10_000L
    ) = StartupUploadCapacityPolicy.measured(
        samples = samples,
        networkIdentity = identity,
        networkGeneration = generation,
        currentNetworkGeneration = currentGeneration,
        validated = validated,
        sameNetwork = sameNetwork,
        metered = metered,
        networkTransport = transport,
        nowElapsedMs = now
    )

    @Test fun acceptsTwoCompleteSamplesOnValidatedMeteredCellularAndUsesTheSlowerRate() {
        val evidence = measured()

        assertEquals(StartupUploadCapacityPolicy.State.MEASURED, evidence.state)
        assertEquals(4_096_000, evidence.lowerSampleBps)
        assertEquals(StartupUploadCapacityPolicy.MAX_TOTAL_BYTES, evidence.bytesSent)
        assertEquals(StartupUploadCapacityPolicy.SAMPLE_COUNT, evidence.sampleCount)
        assertEquals(true, evidence.metered)
        assertEquals("CELLULAR", evidence.networkTransport)
        assertEquals(4_096_000, StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 5L, 10_001L))
    }

    @Test fun estimateRequiresTheSameNetworkIdentityGenerationAndFreshMonotonicAge() {
        val evidence = measured(metered = false, transport = "WIFI")
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 12L, 5L, 10_001L))
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 6L, 10_001L))
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 5L,
            10_000L + StartupUploadCapacityPolicy.MAX_AGE_MS + 1L))
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(evidence, 11L, 5L, 9_999L))
    }

    @Test fun unvalidatedOrGenerationChangedRoutesNeverProduceCapacityEvidence() {
        val samples = listOf(sample(5_000_000), sample(4_000_000))
        val unvalidated = measured(samples, validated = false)
        val changed = measured(samples, currentGeneration = 6L)

        assertEquals(StartupUploadCapacityPolicy.State.UNVALIDATED, unvalidated.state)
        assertEquals(StartupUploadCapacityPolicy.State.NETWORK_CHANGED, changed.state)
        assertNull(unvalidated.lowerSampleBps)
        assertNull(changed.lowerSampleBps)
        assertTrue(StartupUploadCapacityPolicy.describe(
            unvalidated, 11L, 5L, 10_001L).contains("not validated"))
        assertTrue(StartupUploadCapacityPolicy.describe(
            changed, 11L, 6L, 10_001L).contains("result discarded"))
    }

    @Test fun networkSwitchDuringProbeDiscardsAllSamplesEvenIfGenerationCallbackWasLate() {
        val evidence = measured(sameNetwork = false)

        assertEquals(StartupUploadCapacityPolicy.State.NETWORK_CHANGED, evidence.state)
        assertNull(evidence.lowerSampleBps)
        assertTrue(StartupUploadCapacityPolicy.describe(
            evidence, 11L, 5L, 10_001L).contains("result discarded"))
    }

    @Test fun incompleteTimeoutAndRejectedResponsesRemainUnknown() {
        val timeout = measured(listOf(
            sample(5_000_000),
            StartupUploadCapacityPolicy.Sample(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE,
                StartupUploadCapacityPolicy.MAX_SAMPLE_ELAPSED_MS + 1L, 200)
        ))
        val partial = measured(listOf(
            StartupUploadCapacityPolicy.Sample(1_024, 100L, 200), sample(4_000_000)
        ))
        val rejected = measured(listOf(sample(5_000_000), sample(4_000_000, response = 503)))

        assertEquals(StartupUploadCapacityPolicy.State.TIMED_OUT, timeout.state)
        assertEquals(StartupUploadCapacityPolicy.State.FAILED, partial.state)
        assertEquals(StartupUploadCapacityPolicy.State.FAILED, rejected.state)
        assertNull(timeout.lowerSampleBps)
        assertNull(partial.lowerSampleBps)
        assertNull(rejected.lowerSampleBps)
    }

    @Test fun payloadAndSampleBoundsAreEnforcedWithoutIntegerOverflow() {
        val tooMuch = listOf(
            StartupUploadCapacityPolicy.Sample(Int.MAX_VALUE, 100L, 200),
            StartupUploadCapacityPolicy.Sample(Int.MAX_VALUE, 100L, 200)
        )
        val evidence = measured(tooMuch)

        assertEquals(StartupUploadCapacityPolicy.State.FAILED, evidence.state)
        assertNull(evidence.lowerSampleBps)
        assertEquals(StartupUploadCapacityPolicy.MAX_TOTAL_BYTES, evidence.bytesSent)
        assertEquals(262_144, StartupUploadCapacityPolicy.MAX_TOTAL_BYTES)
    }

    @Test fun missingSamplesAndNoNetworkIdentityRemainUnknown() {
        val noSamples = measured(samples = emptyList())
        val noIdentity = measured(identity = null)
        assertEquals(StartupUploadCapacityPolicy.State.UNKNOWN, noSamples.state)
        assertEquals(StartupUploadCapacityPolicy.State.UNKNOWN, noIdentity.state)
        assertNull(StartupUploadCapacityPolicy.usableEstimateBps(noIdentity, 11L, 5L, 10_001L))
    }

    @Test fun disclosuresNameMeteringAndUnknownIsNotDescribedAsAMeasurement() {
        val running = StartupUploadCapacityPolicy.describe(
            evidence = null,
            activeNetworkIdentity = 11L,
            activeNetworkGeneration = 5L,
            nowElapsedMs = 10_000L,
            checking = true,
            activeNetworkMetered = true,
            activeNetworkTransport = "CELLULAR"
        )
        assertTrue(running.contains("mobile data"))
        assertTrue(running.contains("metered"))
        assertTrue(running.contains("may count these bytes or charge"))
        val unknown = StartupUploadCapacityPolicy.describe(
            StartupUploadCapacityPolicy.unknown(), null, null, 10_000L)
        assertTrue(unknown.contains("capacity UNKNOWN"))
        assertTrue(unknown.contains("not a measurement or guarantee"))
        assertFalse(unknown.contains("Mbps to Cloudflare"))
    }
}
