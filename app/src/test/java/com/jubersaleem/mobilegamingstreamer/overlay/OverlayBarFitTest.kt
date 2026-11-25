package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

/** The usable width is the screen minus a fixed margin on each side. */
class OverlayBarFitTest {

    @Test
    fun availableWidthKeepsAMarginOnEachSide() {
        // 12dp each side at 3x density = 36px per side.
        assertEquals(1080 - 72, OverlayBarFit.availablePx(screenWidthPx = 1080, density = 3f))
    }

    @Test
    fun availableWidthNeverGoesNegative() {
        assertEquals(0, OverlayBarFit.availablePx(screenWidthPx = 10, density = 3f))
    }
}
