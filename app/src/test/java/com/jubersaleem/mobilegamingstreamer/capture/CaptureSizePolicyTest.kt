package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Portrait flashing regression: Android's captured-content bounds can jitter
 * by status/navigation-bar insets without any real change to the captured
 * surface. Rebinding the VirtualDisplay for those changes flashes both the
 * phone and every live output.
 */
class CaptureSizePolicyTest {
    @Test
    fun sameOrientationInsetJitterDoesNotRebindTheCaptureSurface() {
        assertFalse(CaptureSizePolicy.requiresSurfaceRebind(1440, 3120, 1440, 3072))
        assertFalse(CaptureSizePolicy.requiresSurfaceRebind(1080, 2340, 1080, 2280))
        assertFalse(CaptureSizePolicy.requiresSurfaceRebind(3120, 1440, 3120, 1400))
        // Exact same size is obviously a no-op.
        assertFalse(CaptureSizePolicy.requiresSurfaceRebind(1440, 3120, 1440, 3120))
        // Invalid observation cannot trigger a destructive rebind.
        assertFalse(CaptureSizePolicy.requiresSurfaceRebind(1440, 3120, 0, 0))
    }

    @Test
    fun orientationFlipAlwaysRebindsOnce() {
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(1440, 3120, 3120, 1440))
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(3120, 1440, 1440, 3120))
        // Even a near-square orientation flip must rebind.
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(1000, 1040, 1040, 1000))
    }

    @Test
    fun largeSameOrientationBoundsChangesStillRebind() {
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(1440, 3120, 1440, 2560))
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(1080, 2340, 1200, 2340))
        assertTrue(CaptureSizePolicy.requiresSurfaceRebind(0, 0, 1440, 3120))
    }
}
