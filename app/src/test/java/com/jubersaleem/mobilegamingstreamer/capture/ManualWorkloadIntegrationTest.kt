package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualWorkloadIntegrationTest {
    @Test fun customSessionObservesPressureWithoutAutomaticFpsOrBitrateCommands() {
        var observations = 0
        val asi = AsiCoordinator().nextSession(automaticWorkload = false, workloadObserver = { observations++ })
        var ownerFps = 60
        var ownerSlots = 2
        val health = SharedNetworkHealth.Assessment(false, true, listOf(0), emptyList(), true, 500_000.0)
        for (n in 0..10) {
            val now = n * 2_000L
            asi.observeMemory(now, false)
            asi.evaluateThermal(now, 3, now, .95f, now)
            val evaluation = asi.evaluateWorkload(now, listOf(AsiCoordinator.WorkloadSample("shared", 60,
                1920L * 1080 * 60, true, sharesNetworkEncoder = true,
                localEvidence = RuntimeWorkloadEvidence.State.PRESSURED)), true)
            asi.executeWorkload(evaluation, { now }) {
                ownerFps = it.plan.groups.getValue("shared").commandedFps
                ownerSlots = it.plan.groups.getValue("shared").commandedSlots
            }
            val network = asi.evaluateNetwork(SustainableAbrPolicy.Sample(now, n * 100_000L, 8_000_000,
                8_000_000, 4_000_000, true, true, 500_000.0), "1080p", 60, true, health)
            assertNull(network.plan.bitrate?.commandId)
            assertEquals(60, ownerFps)
            assertEquals(2, ownerSlots)
            assertTrue(evaluation.explanations.getValue("shared").contains("Custom mode"))
        }
        assertEquals(11, observations)
        assertFalse(asi.snapshot().automaticWorkload)
        assertEquals(AsiCoordinator.State.CAUTION, asi.snapshot().state)
        val next = asi.nextSession()
        assertTrue(next.snapshot().automaticWorkload)
        assertFalse(asi.evaluateWorkload(22000, emptyList(), true).accepted)
    }

    @Test fun customIndependentGroupsKeepTheirOwnRequestedRatesUnderPressure() {
        val asi = AsiCoordinator().nextSession(automaticWorkload = false)
        for (n in 0..12) {
            val now = n * 2000L
            asi.observeMemory(now, false); asi.evaluateThermal(now, 3, now, .95f, now)
            asi.observeIndependentTransport("a", now, true, true, true)
            asi.observeIndependentTransport("b", now, true, false, true)
            val result = asi.evaluateWorkload(now, listOf(
                AsiCoordinator.WorkloadSample("a", 60, 100, true),
                AsiCoordinator.WorkloadSample("b", 30, 100, false)), true)
            assertEquals(60, result.plan.groups.getValue("a").commandedFps)
            assertEquals(30, result.plan.groups.getValue("b").commandedFps)
            assertEquals(2, result.plan.groups.getValue("a").commandedSlots)
            val network = asi.evaluateIndependentNetwork("a", SustainableAbrPolicy.Sample(now, n * 100_000L,
                8_000_000, 8_000_000, 4_000_000, true, true), "1080p", 60, true, true)
            assertNull(network.independentBitrates.getValue("a").commandId)
        }
    }
}
