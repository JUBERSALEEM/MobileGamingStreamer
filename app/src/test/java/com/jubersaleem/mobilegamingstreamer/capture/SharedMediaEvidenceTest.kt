package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class SharedMediaEvidenceTest {
    @Test fun publishingDoesNotProveCaptureToSocketLineage() {
        val output = OutputAggregate.OutputStatus("one", OutputAggregate.OutputState.LIVE,
            bitrateBps = 2_000_000, health = StreamHealth.HEALTHY)
        val result = SharedMediaEvidence.present(output)
        assertEquals(OutputAggregate.OutputState.DEGRADED, result.state)
        assertEquals(StreamHealth.UNKNOWN, result.health)
        assertEquals(output.bitrateBps, result.bitrateBps)
        assertTrue(result.detail.contains("correlation unavailable"))
        val aggregate = OutputAggregate.combineAll(result, emptyList())
        assertTrue(aggregate.alive)
        assertFalse(aggregate.live)
    }

    @Test fun terminalAndConnectingStatesRemainUnchangedAndFailuresArePreserved() {
        for (state in listOf(OutputAggregate.OutputState.IDLE, OutputAggregate.OutputState.CONNECTING,
                OutputAggregate.OutputState.RECONNECTING, OutputAggregate.OutputState.FAILED,
                OutputAggregate.OutputState.STOPPED)) {
            val output = OutputAggregate.OutputStatus("one", state, detail = "original")
            assertEquals(output, SharedMediaEvidence.present(output))
        }
        val degraded = OutputAggregate.OutputStatus("one", OutputAggregate.OutputState.DEGRADED,
            health = StreamHealth.STALLED, detail = "Socket stalled.")
        val result = SharedMediaEvidence.present(degraded)
        assertEquals(StreamHealth.STALLED, result.health)
        assertTrue(result.detail.contains("Socket stalled."))
        assertTrue(result.detail.contains("correlation unavailable"))
    }

    @Test fun missingMediaCorrelationBlocksRecoveryButDoesNotEraseTransportPressure() {
        assertFalse(SharedMediaEvidence.recoveryClear())
        assertTrue(SharedMediaEvidence.recoveryClear(true))
        val healthy = SharedNetworkHealth.assess(1000, listOf(
            SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, 1000, socketWriteBps = 3_000_000.0,
                sampledGeneration = 1, currentGeneration = 1)))
        assertTrue(healthy.healthy)
        val gated = SharedMediaEvidence.constrainIncrease(healthy)
        assertFalse(gated.healthy)
        assertTrue(SharedMediaEvidence.constrainIncrease(healthy, true).healthy)
        assertEquals(healthy.slowestWriteBps, gated.slowestWriteBps)
        assertEquals(healthy.memberGenerations, gated.memberGenerations)
        assertEquals(healthy.unknownSlots, gated.unknownSlots)
        val pressure = SharedNetworkHealth.assess(1000, listOf(
            SharedNetworkHealth.Destination(0, true, StreamHealth.DEGRADED, 1000, queuePressure = true,
                socketWriteBps = 100_000.0, sampledGeneration = 2, currentGeneration = 2)))
        val pressureGated = SharedMediaEvidence.constrainIncrease(pressure)
        assertTrue(pressureGated.pressured)
        assertTrue(pressureGated.allFreshQueuePressure)
        assertEquals(pressure.pressuredWriteBps, pressureGated.pressuredWriteBps)
        assertEquals(pressure.limitingSlots, pressureGated.limitingSlots)
    }
}
