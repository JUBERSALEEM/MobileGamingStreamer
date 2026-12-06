package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderOutputEvidenceTest {
    @Test fun countsProducerBeforeAnyDestinationAndMeasuresWindow() {
        val counter = EncoderOutputCounter(); val tracker = EncoderOutputEvidence()
        assertNull(tracker.sample(1_000, counter.snapshot()))
        counter.record(1_000); counter.record(3_000); counter.record(0)
        val observed = tracker.sample(3_000, counter.snapshot())!!
        assertEquals(2L, observed.frames); assertEquals(4_000L, observed.bytes)
        assertEquals(16_000.0, observed.bitrateBps, 0.001)
        assertEquals(1.0, observed.fps, 0.001)
    }
    @Test fun concurrentSnapshotsStayCoherentAndCountingIsNotPerDestination() {
        val counter = EncoderOutputCounter()
        val workers = (1..4).map { Thread { repeat(2_000) { counter.record(100) } } }
        workers.forEach { it.start() }
        while (workers.any { it.isAlive }) {
            val snapshot = counter.snapshot()
            assertEquals(snapshot.frames * 100L, snapshot.bytes)
        }
        workers.forEach { it.join() }
        assertEquals(8_000L, counter.snapshot().frames)
        assertEquals(800_000L, counter.snapshot().bytes)
    }
    @Test fun oldOrResetCountersCannotInventOutput() {
        val tracker = EncoderOutputEvidence()
        assertNull(tracker.sample(1_000, EncoderOutputCounter.Snapshot(10, 1000)))
        assertNull(tracker.sample(999, EncoderOutputCounter.Snapshot(11, 1100)))
        assertNull(tracker.sample(2_000, EncoderOutputCounter.Snapshot(1, 100)))
        assertNull(tracker.sample(20_000, EncoderOutputCounter.Snapshot(10, 1000)))
        assertEquals(1L, tracker.sample(21_000, EncoderOutputCounter.Snapshot(11, 1100))!!.frames)
    }
    @Test fun onlyFullPostSetterWindowIsAttachedAndNeverClaimsTargetVerified() {
        val asi = AsiCoordinator()
        val plan = asi.requestManualBitrates(10, listOf(AsiCoordinator.ManualBitrateRequest("group", 2_000_000, 4_000_000, false)))
        val id = plan.manualBitrates.getValue("group").commandId!!
        assertTrue(asi.executeBitrate(10, "group", id, clock = { 20 }) { true })
        val overlapping = EncoderOutputEvidence.Window(15, 30, 4, 2000)
        asi.observeEncodedOutput("group", overlapping)
        assertNull(asi.snapshot().executedBitrates.getValue("group").output)
        val after = EncoderOutputEvidence.Window(21, 1021, 25, 4000)
        asi.observeEncodedOutput("group", after)
        val result = asi.snapshot().executedBitrates.getValue("group")
        assertEquals(after, result.output)
        assertEquals(id, result.commandId)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("group").result)
        asi.retire()
        asi.observeEncodedOutput("group", EncoderOutputEvidence.Window(1022, 2022, 30, 8000))
        assertEquals(after, asi.snapshot().executedBitrates.getValue("group").output)
    }
    @Test fun automaticCommandEvidenceSurvivesLaterHoldAndSessionRetirement() {
        val asi = AsiCoordinator()
        asi.updateGroups(10, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val down = AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN, 4_000_000,
            4_000_000, 2_000_000, "pressure")
        val plan = asi.updateNetwork(10, down)
        val id = plan.bitrate!!.commandId!!
        assertTrue(asi.executeBitrate(10, "shared", id, clock = { 20 }) { true })
        asi.updateNetwork(21, down.copy(action = AsiCoordinator.BitrateAction.HOLD, proposedBps = null))
        val window = EncoderOutputEvidence.Window(22, 1022, 30, 10000)
        val observed = asi.observeEncodedOutput("shared", window)
        assertEquals(id, observed.executedBitrates.getValue("shared").commandId)
        assertEquals("AUTO", observed.executedBitrates.getValue("shared").source)
        assertEquals(window, observed.executedBitrates.getValue("shared").output)
        assertTrue(asi.nextSession().snapshot().executedBitrates.isEmpty())
    }
    @Test fun removedGroupCannotAttributeDelayedOutputToItsOldCommand() {
        val asi = AsiCoordinator()
        val group = AsiCoordinator.GroupInput("a", 30, 30, 2, false)
        asi.updateGroups(1, listOf(group), true)
        val id = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false))).manualBitrates.getValue("a").commandId!!
        assertTrue(asi.executeBitrate(2, "a", id) { true })
        asi.updateGroups(3, emptyList(), false)
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(4, 1004, 30, 2000))
        assertFalse(asi.snapshot().executedBitrates.containsKey("a"))
        asi.updateGroups(1005, listOf(group), true)
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(1006, 2006, 30, 2000))
        assertFalse(asi.snapshot().executedBitrates.containsKey("a"))
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertFalse(asi.snapshot().recoveryEligible)
        // Retired effect evidence must not deadlock a safe explicit resubmission.
        asi.observeMemory(2006, false)
        asi.observeAudio(2006, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(2006, 0, 2006, .2f, 2006)
        asi.updateGroups(2006, listOf(group), true)
        asi.observeIndependentTransport("a", 2006, true, false, true)
        val retry = asi.requestManualBitrates(2007, listOf(AsiCoordinator.ManualBitrateRequest("a", 1_000_000, 2_000_000, false))).manualBitrates.getValue("a")
        assertEquals("PENDING", retry.result)
        assertTrue(asi.executeBitrate(2007, "a", retry.commandId!!) { true })
        assertFalse(asi.isBitrateTargetUncertain("a"))
        assertEquals(BitrateOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().bitrateOutputEffects.getValue("a").state)
    }
    @Test fun failedSetterNeverAcceptsOutputAsConfirmation() {
        val asi = AsiCoordinator()
        val id = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 2, 4, false))).manualBitrates.getValue("a").commandId!!
        assertFalse(asi.executeBitrate(1, "a", id) { false })
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(2, 1002, 25, 2000))
        assertFalse(asi.snapshot().executedBitrates.containsKey("a"))
    }
}
