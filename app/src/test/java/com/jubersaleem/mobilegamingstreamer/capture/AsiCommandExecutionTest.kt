package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiCommandExecutionTest {
    private fun request(asi: AsiCoordinator, now: Long, target: Int = 2_000_000) =
        asi.requestManualBitrates(now, listOf(AsiCoordinator.ManualBitrateRequest("a", target, 4_000_000, false)))
            .manualBitrates.getValue("a")

    @Test fun sameValueCommandsHaveUniqueIdsAndOldCannotExecute() {
        val asi = AsiCoordinator()
        val first = request(asi, 1); val second = request(asi, 2)
        assertTrue(first.commandId != second.commandId)
        var calls = 0
        assertFalse(asi.executeBitrate(3, "a", first.commandId!!) { calls++; true })
        assertTrue(asi.executeBitrate(3, "a", second.commandId!!) { calls++; true })
        assertEquals(1, calls)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("a").result)
        assertFalse(asi.executeBitrate(4, "a", second.commandId!!) { calls++; true })
    }

    @Test fun timeoutRetirementAndSessionReplacementPreventExecution() {
        val asi = AsiCoordinator(); var calls = 0
        val timed = request(asi, 0)
        assertFalse(asi.executeBitrate(15_001, "a", timed.commandId!!) { calls++; true })
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
        val pending = request(asi, 16_000)
        val next = asi.nextSession()
        assertTrue(asi.sessionId != next.sessionId)
        assertFalse(asi.executeBitrate(16_001, "a", pending.commandId!!) { calls++; true })
        assertFalse(next.executeBitrate(16_001, "a", pending.commandId!!) { calls++; true })
        assertEquals(0, calls)
    }

    @Test fun retiredProducerCannotGetOrPublishAnActionableWorkloadPlan() {
        var publications = 0
        val asi = AsiCoordinator { publications++ }
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1920L * 1080 * 60, false)
        assertTrue(asi.evaluateWorkload(1, listOf(sample), true).accepted)
        val before = asi.snapshot()
        val count = publications
        val next = asi.nextSession()
        val late = asi.evaluateWorkload(2, listOf(sample), true)
        assertFalse(late.accepted)
        assertTrue(late.explanations.isEmpty())
        assertEquals(before, asi.snapshot())
        assertEquals(count, publications)
        assertTrue(next.evaluateWorkload(2, listOf(sample), true).accepted)
    }

    @Test fun manualDecisionSupersedesPendingAutomaticCommand() {
        val asi = AsiCoordinator()
        val auto = asi.updateNetwork(1, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN,
            4_000_000, 4_000_000, 2_000_000, "pressure")).bitrate!!
        val manual = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("shared", 2_000_000, 4_000_000, true)))
        assertEquals("SUPERSEDED", manual.bitrate!!.result)
        var calls = 0
        assertFalse(asi.executeBitrate(3, "shared", auto.commandId!!) { calls++; true })
        assertTrue(asi.executeBitrate(3, "shared", manual.manualBitrates.getValue("shared").commandId!!) { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun increasedWorkIsRevalidatedAgainstNewThermalPressure() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, .3f, 0, 60))
        asi.observeMemory(0, false)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        val decision = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false))).manualBitrates.getValue("a")
        asi.updateThermal(3, AsiCoordinator.ThermalInput(4, 3, .95f, 3, 15))
        var called = false
        assertFalse(asi.executeBitrate(4, "a", decision.commandId!!) { called = true; true })
        assertFalse(called)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
    }
    @Test fun commandExpirationUsesTimeAfterAcquiringCoordinatorLock() {
        val asi = AsiCoordinator()
        val pending = request(asi, 0)
        var calls = 0
        assertFalse(asi.executeBitrate(1, "a", pending.commandId!!, clock = { 15_001L }) { calls++; true })
        assertEquals(0, calls)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
    }
}
