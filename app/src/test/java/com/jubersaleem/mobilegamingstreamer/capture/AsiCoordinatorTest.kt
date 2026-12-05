package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiCoordinatorTest {
    private fun thermal(now: Long, status: Int? = 0, headroom: Float? = .3f, preview: Int = 60) =
        AsiCoordinator.ThermalInput(status, now, headroom, now, preview)
    private fun group(id: String = "shared", proposed: Int = 60, slots: Int = 2,
        pressure: Boolean = false, shared: Boolean = true) =
        AsiCoordinator.GroupInput(id, 60, proposed, slots, pressure, shared)
    private fun network(action: AsiCoordinator.BitrateAction, proposed: Int? = null, valid: Boolean = true,
        pressure: Boolean = false) = AsiCoordinator.NetworkInput(valid, action, 8_000_000, 4_000_000,
        proposed, "policy recommendation", pressure)

    @Test fun simultaneousPressureAcceptsReductionButRejectsBitrateRecovery() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 3, headroom = .95f, preview = 30))
        val group = asi.updateGroups(1, listOf(group(proposed = 30)), true)
        assertEquals(30, group.groups.getValue("shared").commandedFps)
        val down = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals(2_000_000, down.bitrate!!.commandedBps)
        val up = asi.updateNetwork(3, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        assertNull(up.bitrate!!.commandedBps)
        assertEquals("REJECTED", up.bitrate!!.result)
        assertEquals(4_000_000, up.bitrate!!.appliedBps)
        assertTrue(up.rejected.isNotEmpty())
        assertEquals(down.sequence + 1, up.sequence)
    }

    @Test fun criticalHasPriorityAndUnknownDoesNotRestorePreviewOrFps() {
        val asi = AsiCoordinator()
        asi.updateThermal(1, thermal(1, status = 4, preview = 15))
        val critical = asi.updateGroups(2, listOf(group(proposed = 15)), true)
        assertEquals(AsiCoordinator.State.CRITICAL, critical.state)
        asi.updateThermal(3, AsiCoordinator.ThermalInput(null, 3, null, null, 60))
        val stale = asi.updateGroups(4, listOf(group(proposed = 60)), true)
        assertEquals(15, stale.previewFps)
        assertEquals(15, stale.groups.getValue("shared").commandedFps)
        assertFalse(stale.recoveryEligible)
    }

    @Test fun staleHeadroomCannotBeUsedForRecoveryAfterKnownSample() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 3, headroom = .95f, preview = 30))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        val plan = asi.updateThermal(20_000, AsiCoordinator.ThermalInput(0, 20_000, .95f, 0, 60))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.thermalRisk)
        assertEquals(30, plan.previewFps)
        assertEquals(30, asi.updateGroups(20_001, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun localConsumerPressureDoesNotConstrainHealthySibling() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        val plan = asi.updateGroups(1, listOf(group("slow", 30, 1, true, false),
            group("healthy", 60, 2, false, false)), true)
        assertEquals(30, plan.groups.getValue("slow").commandedFps)
        assertEquals(1, plan.groups.getValue("slow").commandedSlots)
        assertEquals(60, plan.groups.getValue("healthy").commandedFps)
        assertEquals(2, plan.groups.getValue("healthy").commandedSlots)
    }

    @Test fun networkPressureHoldsSharedFpsRecoveryUntilNetworkRecommendationRecovers() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        val held = asi.updateGroups(3, listOf(group()), true)
        assertEquals(30, held.groups.getValue("shared").commandedFps)
        asi.updateNetwork(4, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        val restored = asi.updateGroups(5, listOf(group(proposed = 45)), true)
        assertEquals(45, restored.groups.getValue("shared").commandedFps)
        // The coordinator does not invent the next recovery step; the underlying policy supplies it.
        assertEquals(45, asi.updateGroups(6, listOf(group(proposed = 45)), true).groups.getValue("shared").commandedFps)
    }

    @Test fun failedActuatorIsNotReportedAsAppliedAndStaleCaptureBlocksRecovery() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals("PENDING", plan.bitrate!!.result)
        val failed = asi.recordBitrateResult(3, 2_000_000, false, 4_000_000)
        assertEquals("FAILED", failed.bitrate!!.result)
        assertEquals(4_000_000, failed.bitrate!!.appliedBps)
        val stale = asi.updateNetwork(20_000, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        assertEquals("REJECTED", stale.bitrate!!.result)
        assertNull(stale.bitrate!!.commandedBps)
    }

    @Test fun graduallyRestoresEvenWhenUnderlyingRecommendationAdvancedWhileBlocked() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 4, preview = 15))
        asi.updateGroups(1, listOf(group(proposed = 15)), true)
        asi.updateThermal(2, thermal(2, preview = 60))
        assertEquals(30, asi.snapshot().previewFps)
        assertEquals(30, asi.updateThermal(3, thermal(3, preview = 60)).previewFps)
        assertEquals(30, asi.updateGroups(4, listOf(group()), true).groups.getValue("shared").commandedFps)
        assertEquals(30, asi.updateGroups(5, listOf(group()), true).groups.getValue("shared").commandedFps)
        assertEquals(45, asi.updateThermal(120_002, thermal(120_002, preview = 60)).previewFps)
        assertEquals(45, asi.updateGroups(120_004, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun pressureLatchClearsOnSustainedHealthyDeliveryEvenAtBitrateCeiling() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.HOLD, pressure = true))
        for (time in 0L..90_000L step 10_000L) {
            val now = time + 3
            asi.updateThermal(now, thermal(now))
            asi.updateNetwork(now, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        }
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
        assertEquals(45, asi.updateGroups(90_004, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun newSessionDetachesOldGroupsAndPreservesPreviewSafety() {
        val old = AsiCoordinator()
        old.updateThermal(0, thermal(0, status = 4, preview = 15))
        old.updateGroups(1, listOf(group(proposed = 15)), true)
        val next = old.nextSession()
        old.updateGroups(2, listOf(group(proposed = 15)), true)
        assertTrue(next.snapshot().groups.isEmpty())
        assertEquals(15, next.snapshot().previewFps)
    }

    @Test fun unknownNetworkAndInvalidSignalsDoNotInventCapacity() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.UP, 6_000_000, valid = false))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.networkRisk)
        assertNull(plan.bitrate!!.commandedBps)
    }
}
