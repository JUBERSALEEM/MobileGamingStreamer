package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioPopupMotionTest {
    @Test fun deliberateDownwardGesture() {
        assertTrue(isDeliberatePopupDismiss(10f, 160f, 150f, 400L))
    }
    @Test fun shortScrollFastFlickAndUpwardAreNotDismissal() {
        assertFalse(isDeliberatePopupDismiss(0f, 80f, 150f, 400L))
        assertFalse(isDeliberatePopupDismiss(0f, 160f, 150f, 100L))
        assertFalse(isDeliberatePopupDismiss(0f, -160f, 150f, 400L))
    }
    @Test fun horizontalOrDiagonalGestureIsNotDismissal() {
        assertFalse(isDeliberatePopupDismiss(200f, 160f, 150f, 400L))
        assertFalse(isDeliberatePopupDismiss(-100f, 160f, 150f, 400L))
    }
}
