package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.capture.AsiControlFeed
import com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingAsiModelTest {
    private fun snapshot(at: Long = 10_000, session: Long = 7, auto: Boolean = true) =
        AsiControlFeed.Snapshot(plan = AsiCoordinator.Plan(atMs = at, sessionId = session,
            state = AsiCoordinator.State.CAUTION, automaticWorkload = auto))

    @Test fun currentSessionDisplaysRealStateWithoutInventedMetrics() {
        val view = FloatingAsiModel.render(snapshot(), 10_001, true, true, 7)
        assertEquals("ABR+ CAUTION —fps —k", view.compact)
        assertTrue(view.detail.contains("ABR ON"))
        assertTrue(view.detail.contains("fps —"))
        assertTrue(view.detail.contains("rate —"))
        assertTrue(view.canToggle)
        assertEquals(7L, view.sessionId)
    }
    @Test fun staleFutureRetiredAndReplacedSessionsCannotCommand() {
        val invalid = listOf(
            FloatingAsiModel.render(snapshot(), 15_001, true, true, 7),
            FloatingAsiModel.render(snapshot(), 9_999, true, true, 7),
            FloatingAsiModel.render(snapshot(), 10_001, false, true, 7),
            FloatingAsiModel.render(snapshot(), 10_001, true, true, 8),
            FloatingAsiModel.render(AsiControlFeed.Snapshot(), 10_001, true, true, 7))
        invalid.forEach { assertFalse(it.canToggle); assertEquals(null, it.sessionId) }
    }
    @Test fun customAndUnknownAutoDoNotExposeControl() {
        val custom = FloatingAsiModel.render(snapshot(auto = false), 10_001, true, false, 7)
        assertFalse(custom.canToggle)
        assertTrue(custom.detail.contains("CUSTOM"))
        assertFalse(FloatingAsiModel.render(snapshot(), 10_001, true, null, 7).canToggle)
    }
    @Test fun compactUsesFreshLocalCodecWindowNotARequestedTarget() {
        val plan = snapshot().plan!!.copy(observedCodecOutput = mapOf("a" to
            com.jubersaleem.mobilegamingstreamer.capture.EncoderOutputEvidence.Window(9_000, 10_000, 30, 250_000)))
        val fresh = FloatingAsiModel.render(AsiControlFeed.Snapshot(plan), 10_001, true, true, 7)
        assertTrue(fresh.compact.contains("2000k"))
        assertTrue(fresh.detail.contains("2000 kbps"))
        val old = FloatingAsiModel.render(AsiControlFeed.Snapshot(plan.copy(atMs = 15_001)), 15_001, true, true, 7)
        assertTrue(old.compact.contains("—k"))
        val multiple = plan.copy(observedCodecOutput = plan.observedCodecOutput + ("b" to
            com.jubersaleem.mobilegamingstreamer.capture.EncoderOutputEvidence.Window(9_000, 10_000, 30, 250_000)))
        assertTrue(FloatingAsiModel.render(AsiControlFeed.Snapshot(multiple), 10_001, true, true, 7).compact.contains("—k"))
    }
    @Test fun criticalStillAllowsTurningOffAutomaticBitrate() {
        val plan = snapshot().plan!!.copy(state = AsiCoordinator.State.CRITICAL)
        assertTrue(FloatingAsiModel.render(AsiControlFeed.Snapshot(plan), 10_001, true, true, 7).canToggle)
    }
}
