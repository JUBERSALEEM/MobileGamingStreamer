package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionControlGateTest {
    @Test fun rejectsOldControlsAndConsentAfterReplacementBeforeAnySideEffect() {
        var effects = 0
        fun deliver(requested: String?, current: String?, stopping: Boolean = false,
            resource: Boolean = true, value: Boolean = true) {
            if (LiveSessionControlGate.accepts(requested, current, stopping, resource, value)) effects++
        }
        // Delayed slider, mute, consent and denial from the same old UI.
        repeat(4) { deliver("old", "new") }
        deliver(null, "new"); deliver("", "new"); deliver("new", "new", stopping = true)
        deliver("new", "new", resource = false); deliver("new", "new", value = false)
        assertTrue(effects == 0)
        deliver("new", "new")
        assertTrue(effects == 1)
        assertFalse(LiveSessionControlGate.accepts("old", "new", false, true))
    }
}
