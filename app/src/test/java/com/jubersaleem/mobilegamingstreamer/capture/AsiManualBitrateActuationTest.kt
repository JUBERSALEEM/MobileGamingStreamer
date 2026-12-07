package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiManualBitrateActuationTest {
    @Test fun oneCommandPerEncoderGroupAndFailureDoesNotAffectSiblings() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, .3f, 0, 60))
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateGroups(1, listOf(
            AsiCoordinator.GroupInput("a", 60, 60, 2, false),
            AsiCoordinator.GroupInput("b", 60, 60, 2, false)), true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        asi.observeIndependentTransport("b", 1, true, false, true)
        val groups = listOf(
            AsiManualBitrateActuation.Group(AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false), listOf("a", "a-child")),
            AsiManualBitrateActuation.Group(AsiCoordinator.ManualBitrateRequest("b", 6_000_000, 4_000_000, false), listOf("b")))
        val calls = mutableListOf<String>()
        val result = AsiManualBitrateActuation.apply(2, asi, groups) { id, _ ->
            calls.add(id)
            if (id == "a") throw IllegalStateException("failure")
            true
        }
        assertEquals(listOf("a", "b"), calls)
        assertEquals(mapOf("b" to 6_000_000), result.submittedGroups)
        assertEquals(mapOf("b" to 6_000_000), result.submittedMembers)
        assertEquals("FAILED", asi.snapshot().manualBitrates.getValue("a").result)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("b").result)
    }

    @Test fun realGroupedActuationDoesNotReapplyUntilFreshSafetyAllowsManualRetry() {
        val asi = AsiCoordinator()
        fun clear(now: Long) {
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            asi.observeIndependentTransport("a", now, true, false, true)
        }
        val group = AsiManualBitrateActuation.Group(
            AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false), listOf("a", "child"))
        var calls = 0
        clear(0)
        val failed = AsiManualBitrateActuation.apply(1, asi, listOf(group)) { _, _ -> calls++; false }
        assertTrue(failed.submittedMembers.isEmpty())
        assertTrue(asi.isBitrateTargetUncertain("a"))
        asi.observeIndependentTransport("a", 2, true, true, true)
        val blocked = AsiManualBitrateActuation.apply(3, asi, listOf(group)) { _, _ -> calls++; true }
        assertTrue(blocked.submittedMembers.isEmpty())
        assertEquals(1, calls)
        clear(4)
        val retry = AsiManualBitrateActuation.apply(5, asi, listOf(group)) { _, _ -> calls++; true }
        assertEquals(mapOf("a" to 2_000_000, "child" to 2_000_000), retry.submittedMembers)
        assertEquals(2, calls)
        assertFalse(asi.isBitrateTargetUncertain("a"))
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("a").result)
    }

    @Test fun allSharedMembersReceiveSameAcknowledgedCommandWithoutDoubleRetune() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(4, 0, .95f, 0, 15))
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 60, 15, 1, true)), true)
        var calls = 0
        val group = AsiManualBitrateActuation.Group(
            AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false), listOf("a", "a-child"))
        val result = AsiManualBitrateActuation.apply(2, asi, listOf(group)) { _, _ -> calls++; true }
        assertEquals(1, calls)
        assertEquals(mapOf("a" to 2_000_000, "a-child" to 2_000_000), result.submittedMembers)
        assertFalse(asi.snapshot().manualBitrates.getValue("a").result == "APPLIED")
        assertTrue(asi.snapshot().manualBitrates.getValue("a").result.contains("UNVERIFIED"))
    }
    @Test fun changedOwnerDuringSetterIsNotReportedSubmittedAndDoesNotBlockSibling() {
        val asi = AsiCoordinator()
        val groups = listOf("a", "b").map { id -> AsiManualBitrateActuation.Group(
            AsiCoordinator.ManualBitrateRequest(id, 2_000_000, 4_000_000, false), listOf(id)) }
        var ownerCurrent = true
        val calls = mutableListOf<String>()
        val result = AsiManualBitrateActuation.apply(1, asi, groups,
            validate = { id, _ -> id != "a" || ownerCurrent }) { id, _ ->
            calls.add(id)
            if (id == "a") ownerCurrent = false
            true
        }
        assertEquals(listOf("a", "b"), calls)
        assertEquals(mapOf("b" to 2_000_000), result.submittedGroups)
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertFalse(asi.isBitrateTargetUncertain("b"))
        assertEquals("FAILED", asi.snapshot().manualBitrates.getValue("a").result)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("b").result)
    }

    @Test fun slowOrBackwardsSetterCompletionLeavesTargetUncertain() {
        for (end in listOf(15_101L, 99L)) {
            val asi = AsiCoordinator()
            val group = AsiManualBitrateActuation.Group(
                AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false), listOf("a"))
            var now = 100L
            val result = AsiManualBitrateActuation.apply(100, asi, listOf(group), clock = { now }) { _, _ ->
                now = end
                true
            }
            assertTrue(result.submittedGroups.isEmpty())
            assertTrue(asi.isBitrateTargetUncertain("a"))
        }
    }

    @Test fun groupPreconditionRejectionDoesNotContaminateCodecTargetOrSibling() {
        val asi = AsiCoordinator(); var calls = 0
        val groups = listOf("a", "b").map { id -> AsiManualBitrateActuation.Group(
            AsiCoordinator.ManualBitrateRequest(id, 2_000_000, 4_000_000, false), listOf(id)) }
        val result = AsiManualBitrateActuation.apply(1, asi, groups, validate = { id, _ -> id != "a" }) { _, _ -> calls++; true }
        assertEquals(1, calls)
        assertEquals(mapOf("b" to 2_000_000), result.submittedGroups)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
        assertEquals(null, asi.snapshot().manualBitrates.getValue("a").commandId)
        assertEquals(null, asi.snapshot().manualBitrates.getValue("a").commandedBps)
        assertFalse(asi.isBitrateTargetUncertain("a"))
    }

}
