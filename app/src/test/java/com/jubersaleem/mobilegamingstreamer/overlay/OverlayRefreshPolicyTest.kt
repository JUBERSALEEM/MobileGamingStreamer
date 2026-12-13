package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayRefreshPolicyTest {
    @Test fun constrainedPreviewReducesOptionalRefreshAndRestoresAfterRecovery() {
        assertEquals(1_000L, OverlayRefreshPolicy.intervalMs(false))
        assertEquals(3_000L, OverlayRefreshPolicy.intervalMs(true))
        assertEquals(1_000L, OverlayRefreshPolicy.intervalMs(false))
    }
    @Test fun onlyVisibleAttachedPillFormats() {
        assertFalse(OverlayRefreshPolicy.shouldRefresh(false, false))
        assertFalse(OverlayRefreshPolicy.shouldRefresh(false, true))
        assertFalse(OverlayRefreshPolicy.shouldRefresh(true, false))
        assertTrue(OverlayRefreshPolicy.shouldRefresh(true, true))
    }
}
