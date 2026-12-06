package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiMemoryPreviewTest {
    @Test fun lowMemoryLimitsOptionalPreviewAndMissingSamplesDoNotRestoreIt() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        val limited = asi.observeMemory(1, true)
        assertEquals(30, limited.previewFps)
        assertTrue(limited.memoryPreviewLimited)
        assertEquals(30, asi.observeMemory(10_000, null).previewFps)
        assertTrue(asi.snapshot().memoryPreviewLimited)
    }
    @Test fun clearSamplesMustBeContinuousForOneMinuteAndThermalMustBeFresh() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        asi.observeMemory(1, true)
        for (now in 10_000L..70_000L step 10_000L) {
            asi.updateThermal(now, AsiCoordinator.ThermalInput(0, now, null, null, 60))
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
        }
        assertFalse(asi.snapshot().memoryPreviewLimited)
        assertEquals(45, asi.snapshot().previewFps)
        asi.updateThermal(80_000, AsiCoordinator.ThermalInput(0, 80_000, null, null, 60))
        assertEquals(45, asi.snapshot().previewFps)
    }
    @Test fun newMemoryPressureBlocksPendingIncreasesButNotDecreases() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        val up = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("a", 6, 4, false))).manualBitrates.getValue("a")
        asi.observeMemory(3, true)
        assertFalse(asi.executeBitrate(4, "a", up.commandId!!) { true })
        val down = asi.requestManualBitrates(5, listOf(AsiCoordinator.ManualBitrateRequest("a", 2, 4, false))).manualBitrates.getValue("a")
        assertTrue(asi.executeBitrate(6, "a", down.commandId!!) { true })
    }
    @Test fun staleGapInterruptsRecoveryAndPressureSurvivesSessionReplacement() {
        val asi = AsiCoordinator(); asi.observeMemory(0, true); asi.observeMemory(10_000, false); asi.observeAudio(10_000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.observeMemory(50_000, false); asi.observeAudio(50_000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.observeMemory(60_000, false); asi.observeAudio(60_000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val next = asi.nextSession()
        assertTrue(next.snapshot().previewFps <= 30)
        assertTrue(next.observeMemory(70_000, null).memoryPreviewLimited)
        assertTrue(next.observeMemory(80_000, false).memoryPreviewLimited)
    }
    @Test fun unknownAndStaleMemoryHoldRecoveryAndManualIncrease() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 60, 30, 1, true)), true)
        var plan = asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        assertEquals(30, plan.groups.getValue("a").commandedFps)
        asi.observeMemory(2, false); asi.observeAudio(2, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.observeIndependentTransport("a", 2, true, false, true)
        plan = asi.updateGroups(3, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        assertEquals(45, plan.groups.getValue("a").commandedFps)
        asi.updateThermal(20_000, AsiCoordinator.ThermalInput(0, 20_000, null, null, 60))
        plan = asi.updateGroups(20_000, listOf(AsiCoordinator.GroupInput("b", 60, 60, 2, false)), true)
        asi.observeIndependentTransport("b", 20_000, true, false, true)
        val stale = asi.requestManualBitrates(20_000, listOf(AsiCoordinator.ManualBitrateRequest("b", 6, 4, false)))
        assertEquals("REJECTED", stale.manualBitrates.getValue("b").result)
        assertFalse(plan.recoveryEligible)
        asi.observeMemory(20_001, false); asi.observeAudio(20_001, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals("PENDING", asi.requestManualBitrates(20_001, listOf(AsiCoordinator.ManualBitrateRequest("b", 6, 4, false))).manualBitrates.getValue("b").result)
    }
    @Test fun contradictorySameTimeMemoryCannotAuthorizeAnIncrease() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val request = AsiCoordinator.ManualBitrateRequest("a", 6, 4, false)
        val id = asi.requestManualBitrates(1, listOf(request)).manualBitrates.getValue("a").commandId!!
        asi.observeMemory(2, null)
        asi.observeMemory(2, false)
        asi.observeMemory(2, false)
        assertFalse(asi.executeBitrate(2, "a", id) { true })
        assertEquals("REJECTED", asi.requestManualBitrates(2, listOf(request)).manualBitrates.getValue("a").result)
        asi.observeMemory(3, false)
        assertEquals("PENDING", asi.requestManualBitrates(3, listOf(request)).manualBitrates.getValue("a").result)
    }
    @Test fun memoryConflictPreservesPressureAcrossRepeatedTicksAndSessionChange() {
        val asi = AsiCoordinator()
        asi.observeMemory(1, false)
        assertTrue(asi.observeMemory(1, true).memoryPreviewLimited)
        assertTrue(asi.observeMemory(1, false).memoryPreviewLimited)
        val next = asi.nextSession()
        assertTrue(next.observeMemory(1, false).memoryPreviewLimited)
        assertTrue(next.observeMemory(2, false).memoryPreviewLimited)
    }
    @Test fun staleMemoryAtExecutionRejectsPreviouslyApprovedIncrease() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, null, null, 60))
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val id = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 6, 4, false))).manualBitrates.getValue("a").commandId!!
        asi.observeMemory(2, null)
        assertFalse(asi.executeBitrate(3, "a", id) { true })
    }
}
