package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayRefreshPolicyTest {
    @Test fun onlyVisibleAttachedPillFormats() {
        assertFalse(OverlayRefreshPolicy.shouldRefresh(false, false))
        assertFalse(OverlayRefreshPolicy.shouldRefresh(false, true))
        assertFalse(OverlayRefreshPolicy.shouldRefresh(true, false))
        assertTrue(OverlayRefreshPolicy.shouldRefresh(true, true))
    }
}
