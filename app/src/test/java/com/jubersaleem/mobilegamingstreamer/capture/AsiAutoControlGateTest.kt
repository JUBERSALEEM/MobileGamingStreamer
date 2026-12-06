package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiAutoControlGateTest {
    @Test fun onlyAnActiveMatchingSessionWithAnExplicitValueCanChangeAuto() {
        assertTrue(AsiAutoControlGate.accepts(4, 4, false, true, true))
        assertFalse(AsiAutoControlGate.accepts(3, 4, false, true, true))
        assertFalse(AsiAutoControlGate.accepts(-1, -1, false, true, true))
        assertFalse(AsiAutoControlGate.accepts(4, 4, true, true, true))
        assertFalse(AsiAutoControlGate.accepts(4, 4, false, false, true))
        assertFalse(AsiAutoControlGate.accepts(4, 4, false, true, false))
    }

    @Test fun switchingAutoOffAndBackOnRearmsSharedPressureEvidence() {
        val asi = AsiCoordinator()
        val health = SharedNetworkHealth.Assessment(healthy = false, pressured = true, limitingSlots = listOf(0), unknownSlots = emptyList(), freshQueuePressure = true, allFreshQueuePressure = true, memberSlots = setOf(0))
        fun sample(n: Int) = SustainableAbrPolicy.Sample(n * 5_000L, n * 625_000L, 8_000_000, 8_000_000, 4_000_000, true, true)
        for (n in 0..2) asi.evaluateNetwork(sample(n), "1080p", 30, true, health)
        asi.resetAutomaticBitrateEvidence(10_001)
        asi.evaluateNetwork(sample(3), "1080p", 30, false, health)
        assertTrue(asi.evaluateNetwork(sample(4), "1080p", 30, true, health).plan.bitrate!!.commandedBps == null)
        assertTrue(asi.evaluateNetwork(sample(5), "1080p", 30, true, health).plan.bitrate!!.commandedBps == null)
        assertTrue(asi.evaluateNetwork(sample(6), "1080p", 30, true, health).plan.bitrate!!.commandedBps == null)
        assertTrue(asi.evaluateNetwork(sample(7), "1080p", 30, true, health).plan.bitrate!!.commandedBps == 6_000_000)
    }

    @Test fun toggleCancelsPendingAutomaticButPreservesPendingManual() {
        val asi = AsiCoordinator()
        var proposal: AsiCoordinator.ManualBitratePlan? = null
        for (n in 0..3) {
            val sample = SustainableAbrPolicy.Sample(n * 5_000L, n * 625_000L, 8_000_000, 8_000_000, 4_000_000, true, true)
            proposal = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true).independentBitrates.getValue("a")
        }
        val autoId = proposal!!.commandId!!
        val manual = asi.requestManualBitrates(15_000, listOf(AsiCoordinator.ManualBitrateRequest("b", 4_000_000, 8_000_000, false)))
            .manualBitrates.getValue("b").commandId!!
        asi.resetAutomaticBitrateEvidence(15_001)
        assertFalse(asi.executeBitrate(15_001, "a", autoId) { true })
        assertTrue(asi.executeBitrate(15_001, "b", manual) { true })
        assertTrue(asi.snapshot().independentBitrates.getValue("a").result == "SUPERSEDED")
    }
}
