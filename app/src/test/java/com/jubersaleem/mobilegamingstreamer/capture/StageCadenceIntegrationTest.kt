package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Production coordinator and presentation with fake-clock capture/codec counters. */
class StageCadenceIntegrationTest {
    @Test fun captureAndCodecDisagreementIsLabeledNotPromotedToReceiverTruth() {
        val capture = CaptureCadenceTracker()
        val codec = EncoderCadenceTracker()
        capture.sample(1_000); codec.sample(1_000, 0)
        repeat(60) { capture.acquired() }
        val acquired = capture.sample(3_000)!!
        val encoded = codec.sample(3_000, 120)!!
        val asi = AsiCoordinator()
        asi.evaluateThermal(3_000, 0, 3_000, .2f, 3_000)
        val result = asi.evaluateWorkload(3_000, listOf(AsiCoordinator.WorkloadSample(
            "shared", 60, 1920L * 1080 * 60, false, sharesNetworkEncoder = true,
            hasMailbox = false, encodedCadence = encoded, captureCadence = acquired)), true)
        assertEquals(60, result.plan.groups.getValue("shared").requestedFps)
        val feed = AsiControlFeed.Snapshot(result.plan)
        val text = AsiControlModel.render(feed, 3_001, true).workload.joinToString("\n") { it.label + ": " + it.value }
        assertTrue(text.contains("Capture acquired · shared: 30.0 fps"))
        assertTrue(text.contains("Codec cadence · shared: 60.0 fps"))
        assertTrue(text.contains("not game FPS"))
        assertTrue(text.contains("not unique capture frames or receiver playback"))
        val stale = AsiControlModel.render(feed, 8_001, true).workload.joinToString("\n") { it.value }
        assertFalse(stale.contains("30.0 fps"))
        assertFalse(stale.contains("60.0 fps"))
    }
    @Test fun sharedCaptureIsNotMistakenForIndependentCodecCadences() {
        val asi = AsiCoordinator()
        val capture = CaptureCadenceTracker.Observation(3_000, 2_000, 60, 30.0)
        val a = EncoderCadenceTracker.Observation(3_000, 2_000, 120, 60.0)
        val b = EncoderCadenceTracker.Observation(3_000, 2_000, 30, 15.0)
        val plan = asi.evaluateWorkload(3_000, listOf(
            AsiCoordinator.WorkloadSample("a", 60, 1, false, encodedCadence = a, captureCadence = capture),
            AsiCoordinator.WorkloadSample("b", 30, 1, false, encodedCadence = b, captureCadence = capture)), true).plan
        val groups = plan.measurements!!.groups.value!!
        assertEquals(30.0, groups[0].captureCadence!!.fps, .001)
        assertEquals(60.0, groups[0].encodedCadence!!.fps, .001)
        assertEquals(15.0, groups[1].encodedCadence!!.fps, .001)
    }
}
