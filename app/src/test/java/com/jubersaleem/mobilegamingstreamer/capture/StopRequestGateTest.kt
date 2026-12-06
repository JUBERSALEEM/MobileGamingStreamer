package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.overlay.StopConfirmation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real confirmation and service admission rules together; no Android resources. */
class StopRequestGateTest {
    @Test fun oldConfirmationAndDelayedRequestCannotStopReplacement() {
        val confirmation = StopConfirmation()
        assertFalse(confirmation.onTap(1_000, "first"))
        assertFalse(confirmation.onTap(1_100, "second"))
        assertTrue(confirmation.onTap(1_200, "second"))
        assertFalse(StopRequestGate.accepts(true, "first", "second"))
        assertTrue(StopRequestGate.accepts(true, "second", "second"))
    }
    @Test fun invalidOrRetiredScopedRequestCannotStopAnything() {
        assertFalse(StopRequestGate.accepts(true, null, "second"))
        assertFalse(StopRequestGate.accepts(true, "", ""))
        assertFalse(StopRequestGate.accepts(true, "first", null))
        assertFalse(StopRequestGate.accepts(true, "first", ""))
    }
    @Test fun deliberateLegacyRequestStillWorks() {
        assertTrue(StopRequestGate.accepts(false, null, "current"))
    }
}
