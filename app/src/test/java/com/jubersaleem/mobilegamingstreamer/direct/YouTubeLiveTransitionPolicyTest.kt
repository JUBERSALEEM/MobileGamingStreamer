package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.*
import org.junit.Test

class YouTubeLiveTransitionPolicyTest {
    @Test fun monitorEnabledMustTestBeforeLive() {
        assertEquals("testing", YouTubeLiveTransitionPolicy.next("ready", true, true))
        assertEquals("live", YouTubeLiveTransitionPolicy.next("testing", true, true))
    }
    @Test fun monitorDisabledCanGoDirectlyLive() {
        assertEquals("live", YouTubeLiveTransitionPolicy.next("ready", false, true))
    }
    @Test fun noWritesBeforeExactBoundStreamIsActive() {
        listOf("ready", "testing", "live").forEach {
            assertNull(YouTubeLiveTransitionPolicy.next(it, true, false))
            assertNull(YouTubeLiveTransitionPolicy.next(it, false, false))
        }
    }
    @Test fun pendingTerminalAndUnknownStatesAreReadOnly() {
        listOf(null, "", "created", "testStarting", "liveStarting", "live", "complete", "revoked").forEach {
            assertNull(YouTubeLiveTransitionPolicy.next(it, true, true))
        }
    }
}
