package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Presentation of production coordinator inputs; no audible or synchronization claim. */
class AudioLegDiagnosisTest {
    private val sample = listOf(AsiCoordinator.WorkloadSample("a", 30, 100, false))
    @Test fun inputStallAndAacStallAreSeparatelyVisibleAndBecomeStale() {
        var view = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { view = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        asi.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.STALLED,
            AsiCoordinator.AudioLegs(1_000, AudioCaptureProgress.State.STALLED, AudioEncodedProgress.State.LOCAL_PROGRESS))
        var rows = AsiControlModel.render(view, 1_001, true).signals.associate { it.label to it.value }
        assertTrue(rows.getValue("PCM input").contains("stalled"))
        assertTrue(rows.getValue("AAC output").contains("progressing"))
        asi.evaluateWorkload(2_000, sample, true, AudioEncodedProgress.State.STALLED,
            AsiCoordinator.AudioLegs(2_000, AudioCaptureProgress.State.LOCAL_PROGRESS, AudioEncodedProgress.State.STALLED))
        rows = AsiControlModel.render(view, 2_001, true).signals.associate { it.label to it.value }
        assertTrue(rows.getValue("PCM input").contains("progressing"))
        assertTrue(rows.getValue("AAC output").contains("stalled"))
        rows = AsiControlModel.render(view, 7_001, true).signals.associate { it.label to it.value }
        assertEquals("Unknown or unavailable", rows.getValue("PCM input"))
        assertEquals("Unknown or unavailable", rows.getValue("AAC output"))
    }
    @Test fun contradictoryAndDuplicateSameTickCannotManufactureLegDiagnosis() {
        val asi = AsiCoordinator()
        val a = AsiCoordinator.AudioLegs(1_000, AudioCaptureProgress.State.STALLED, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val b = AsiCoordinator.AudioLegs(1_000, AudioCaptureProgress.State.LOCAL_PROGRESS, AudioEncodedProgress.State.STALLED)
        asi.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.STALLED, a)
        asi.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.STALLED, b)
        assertNull(asi.snapshot().audioLegs)
        asi.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.STALLED, a)
        assertNull(asi.snapshot().audioLegs)
        asi.evaluateWorkload(2_000, sample, true, AudioEncodedProgress.State.LOCAL_PROGRESS,
            AsiCoordinator.AudioLegs(2_000, AudioCaptureProgress.State.LOCAL_PROGRESS, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertEquals(2_000L, asi.snapshot().audioLegs!!.atMs)
        asi.retire()
        asi.evaluateWorkload(3_000, sample, true, AudioEncodedProgress.State.STALLED,
            AsiCoordinator.AudioLegs(3_000, AudioCaptureProgress.State.STALLED, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertEquals(2_000L, asi.snapshot().audioLegs!!.atMs)
    }
    @Test fun unknownAndReplacementSessionNeverReusePriorLegs() {
        var view = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { view = it }
        val oldTicket = feed.begin(true)
        val old = AsiCoordinator(onDecision = { feed.publish(oldTicket, it) })
        old.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.LOCAL_PROGRESS,
            AsiCoordinator.AudioLegs(1_000, AudioCaptureProgress.State.LOCAL_PROGRESS, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertTrue(AsiControlModel.render(view, 1_000, true).signals.any { it.label == "PCM input" && it.value.contains("progressing") })
        val newTicket = feed.begin(true)
        val current = AsiCoordinator(onDecision = { feed.publish(newTicket, it) })
        current.evaluateWorkload(2_000, sample, true, AudioEncodedProgress.State.UNKNOWN,
            AsiCoordinator.AudioLegs(2_000, null, AudioEncodedProgress.State.UNKNOWN))
        old.evaluateWorkload(3_000, sample, true, AudioEncodedProgress.State.LOCAL_PROGRESS,
            AsiCoordinator.AudioLegs(3_000, AudioCaptureProgress.State.LOCAL_PROGRESS, AudioEncodedProgress.State.LOCAL_PROGRESS))
        val rows = AsiControlModel.render(view, 3_000, true).signals.associate { it.label to it.value }
        assertEquals("Unknown or unavailable", rows.getValue("PCM input"))
        assertEquals("Unknown or unavailable", rows.getValue("AAC output"))
    }
    @Test fun contradictoryLegAggregateRevokesApprovedIncreaseBeforeSetter() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.observeIndependentTransport("a", 0, true, false, true)
        asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val request = AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false)
        val command = asi.requestManualBitrates(1, listOf(request)).manualBitrates.getValue("a").commandId!!
        asi.evaluateWorkload(2, sample, true, AudioEncodedProgress.State.LOCAL_PROGRESS,
            AsiCoordinator.AudioLegs(2, AudioCaptureProgress.State.STALLED, AudioEncodedProgress.State.LOCAL_PROGRESS))
        var called = false
        assertFalse(asi.executeBitrate(2, "a", command) { called = true; true })
        assertFalse(called)
        assertNull(asi.requestManualBitrates(2, listOf(request)).manualBitrates.getValue("a").commandId)
    }
    @Test fun mismatchedLegsAreNotDisplayed() {
        val asi = AsiCoordinator()
        asi.evaluateWorkload(1_000, sample, true, AudioEncodedProgress.State.LOCAL_PROGRESS,
            AsiCoordinator.AudioLegs(1_000, AudioCaptureProgress.State.STALLED, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertNull(asi.snapshot().audioLegs)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, asi.snapshot().audioState)
    }
}
