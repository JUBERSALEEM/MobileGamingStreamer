package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedNetworkHealthTest {
    private fun dest(slot: Int, health: StreamHealth = StreamHealth.HEALTHY, at: Long? = 10_000L,
        ready: Boolean = true) = SharedNetworkHealth.Destination(slot, ready, health, at)

    @Test fun allActiveDestinationsNeedFreshHealthyEvidence() {
        val all = SharedNetworkHealth.assess(10_001, listOf(dest(0), dest(1)))
        assertTrue(all.healthy)
        assertFalse(all.pressured)
        val empty = SharedNetworkHealth.assess(10_001, emptyList())
        assertFalse(empty.healthy)
    }

    @Test fun slowSiblingConstrainsCommonRecoveryWithoutClaimingCapacity() {
        val result = SharedNetworkHealth.assess(10_001, listOf(dest(0), dest(1, StreamHealth.DEGRADED)))
        assertFalse(result.healthy)
        assertTrue(result.pressured)
        assertEquals(listOf(1), result.limitingSlots)
    }

    @Test fun missingStaleFutureAndReconnectAreUnknownNotHealthy() {
        val result = SharedNetworkHealth.assess(30_001, listOf(dest(0, at = null), dest(1, at = 10_000),
            dest(2, at = 30_002), dest(3, at = 30_001, ready = false)))
        assertFalse(result.healthy)
        assertFalse(result.pressured)
        assertEquals(listOf(0, 1, 2, 3), result.unknownSlots)
    }

    @Test fun queuePressureIsOnlyUsedFromFreshReadyDestinations() {
        val p = dest(1).copy(queuePressure = true)
        assertTrue(SharedNetworkHealth.assess(10_001, listOf(dest(0), p)).freshQueuePressure)
        assertFalse(SharedNetworkHealth.assess(30_001, listOf(p)).freshQueuePressure)
        assertFalse(SharedNetworkHealth.assess(10_001, listOf(p.copy(ready = false))).freshQueuePressure)
    }

    @Test fun stalePressureIsUnknownNotCurrentPressure() {
        val result = SharedNetworkHealth.assess(30_001, listOf(dest(1, StreamHealth.STALLED, 10_000)))
        assertFalse(result.healthy)
        assertFalse(result.pressured)
        assertEquals(listOf(1), result.unknownSlots)
    }
    @Test fun sharedCodecProgressIsIndependentOfPrimaryTransportAndMustBeFresh() {
        val recent = EncoderOutputEvidence.Window(10_000, 12_000, 60, 1_000_000)
        assertTrue(SharedNetworkHealth.codecProgress(12_000, recent))
        assertTrue(SharedNetworkHealth.codecProgress(27_000, recent))
        assertFalse(SharedNetworkHealth.codecProgress(27_001, recent))
        assertFalse(SharedNetworkHealth.codecProgress(11_999, recent))
        assertFalse(SharedNetworkHealth.codecProgress(12_000, recent.copy(frames = 0)))
        assertFalse(SharedNetworkHealth.codecProgress(12_000, recent.copy(bytes = 0)))
        assertFalse(SharedNetworkHealth.codecProgress(12_000, null))
    }

}
