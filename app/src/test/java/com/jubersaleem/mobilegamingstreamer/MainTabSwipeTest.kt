package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainTabSwipeTest {
    @Test fun leftAdvancesAndRightReturns() {
        assertEquals("ACCOUNTS", swipedMainTab("SCENES", -100f))
        assertEquals("OUTPUT_ENGINEERING", swipedMainTab("ACCOUNTS", -100f))
        assertEquals("DIAGNOSTICS", swipedMainTab("OUTPUT_ENGINEERING", -100f))
        assertEquals("STREAM", swipedMainTab("SCENES", 100f))
    }
    @Test fun edgesDoNotWrap() {
        assertNull(swipedMainTab("STREAM", 100f))
        assertNull(swipedMainTab("DIAGNOSTICS", -100f))
        assertNull(swipedMainTab("SETTINGS", -100f))
    }
    @Test fun nestedRoutesAndInvalidDistancesDoNothing() {
        assertNull(swipedMainTab("APPEARANCE", -100f))
        assertNull(swipedMainTab("AUDIO", Float.NaN))
        assertNull(swipedMainTab("AUDIO", 0f))
    }
}
