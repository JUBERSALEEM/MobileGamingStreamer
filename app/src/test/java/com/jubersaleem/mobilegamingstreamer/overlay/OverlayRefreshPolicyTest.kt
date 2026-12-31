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
    /** Chat must stay quiet while hidden by the user or detached entirely. */
    @Test fun chatIsHiddenWhenUserDismissedOrDetached() {
        assertFalse(OverlayRefreshPolicy.chatHidden(true, false))
        assertTrue(OverlayRefreshPolicy.chatHidden(true, true))
        assertTrue(OverlayRefreshPolicy.chatHidden(false, false))
        assertTrue(OverlayRefreshPolicy.chatHidden(false, true))
    }
    /** Layer-2 cards must hide whenever their ticker is stopped. */
    @Test fun cardsVisibleRequiresRunningTickerAndVisibleOverlay() {
        assertTrue(OverlayRefreshPolicy.cardsVisible(true, true, false))
        assertFalse(OverlayRefreshPolicy.cardsVisible(false, true, false))
        assertFalse(OverlayRefreshPolicy.cardsVisible(true, false, false))
        assertFalse(OverlayRefreshPolicy.cardsVisible(true, true, true))
    }
}
