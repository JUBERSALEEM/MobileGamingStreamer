package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Actual output projection through capture lifecycle plus transport evidence. */
class CaptureOutputHealthTest {
    @Test fun repeatedSocketVideoCannotHideInterruptedSharedCapture() {
        var now = 1_000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(true, 2_000, config = true); stats.written(true, 2_000, keyframe = true)
        val live = OutputAggregate.OutputStatus("A", OutputAggregate.OutputState.LIVE)
        var capture = CaptureSessionPolicy.onCaptureStarted(CaptureSessionState())
        assertEquals(OutputAggregate.OutputState.LIVE, CaptureOutputHealth.present(DeliveryHealth.present(live, stats.snapshot(), now), capture.phase).state)
        capture = CaptureSessionPolicy.onProjectionStopped(capture)
        now += 1_000; stats.written(true, 2_000) // a retained frame or overlay can still be written
        val outputs = listOf("A", "B").map { label -> CaptureOutputHealth.present(
            DeliveryHealth.present(live.copy(label = label), stats.snapshot(), now), capture.phase) }
        assertTrue(outputs.all { it.state == OutputAggregate.OutputState.DEGRADED })
        val aggregate = OutputAggregate.combineAll(outputs.first(), outputs.drop(1))
        assertFalse(aggregate.live)
        assertTrue(aggregate.alive) // do not disconnect or drop either destination
        assertTrue(outputs.first().detail.contains("capture", ignoreCase = true))
        capture = CaptureSessionPolicy.onReauthStarted(capture)
        assertEquals(OutputAggregate.OutputState.DEGRADED, CaptureOutputHealth.present(live, capture.phase).state)
        capture = CaptureSessionPolicy.onFramesResumed(capture)
        assertEquals(OutputAggregate.OutputState.LIVE, CaptureOutputHealth.present(live, capture.phase).state)
        // Capture producer return alone is not downstream/receiver proof; this
        // restores the existing transport status, not a claim of frame lineage.
    }
    @Test fun captureInterruptionNeverMasksTerminalOrRetryState() {
        for (state in listOf(OutputAggregate.OutputState.FAILED, OutputAggregate.OutputState.RECONNECTING,
            OutputAggregate.OutputState.CONNECTING, OutputAggregate.OutputState.STOPPED)) {
            val status = OutputAggregate.OutputStatus("A", state, detail = "transport state")
            assertEquals(status, CaptureOutputHealth.present(status, CapturePhase.TEMPORARILY_UNAVAILABLE))
        }
    }
    @Test fun interruptionMessagesKeepSpecificFailuresAndDoNotGrowOnRepeatedUpdates() {
        val phase = CapturePhase.REAUTHORIZATION_REQUIRED
        val denied = CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE
        assertEquals(denied, CaptureOutputHealth.message(phase, true, denied))
        val cleanup = "Previous capture cleanup failed. Stop the broadcast before starting again."
        val projected = CaptureOutputHealth.message(phase, true, cleanup)
        assertTrue(projected.contains(cleanup))
        assertTrue(projected.contains(CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE))
        assertEquals(projected, CaptureOutputHealth.message(phase, true, projected))
        assertEquals(cleanup, CaptureOutputHealth.message(phase, false, cleanup))
    }

}
