package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Transient portrait/landscape resize bursts must not detach the capture surface repeatedly. */
class CaptureSizeSettlerTest {
    @Test fun transientRotationBurstReturningToLiveSizeCancelsRebind() {
        val settler = CaptureSizeSettler(settleMs = 200L, minApplyGapMs = 600L)
        settler.reset(1080, 2400, -1_000L)
        assertNull(settler.observe(2400, 1080, 100L))
        assertNull(settler.observe(1080, 2400, 140L))
        assertNull(settler.flush(1_000L))
        assertNull(settler.pending())
    }

    @Test fun persistentOrientationChangeAppliesOnceAfterSettling() {
        val settler = CaptureSizeSettler(settleMs = 200L, minApplyGapMs = 600L)
        settler.reset(1080, 2400, -1_000L)
        assertNull(settler.observe(2400, 1080, 100L))
        assertNull(settler.observe(2400, 1080, 200L))
        assertNull(settler.flush(300L)) // 100 ms stable, settle needs 200 ms
        assertEquals(CaptureSizeSettler.Size(2400, 1080), settler.flush(400L))
        assertNull(settler.flush(5_000L))
        // A second identical callback does not rebind again.
        assertNull(settler.observe(2400, 1080, 5_100L))
    }

    @Test fun newestSizeWinsAndMinimumGapPreventsRapidSurfaceChurn() {
        val settler = CaptureSizeSettler(settleMs = 100L, minApplyGapMs = 600L)
        settler.reset(1080, 2400, -1_000L)
        assertNull(settler.observe(2400, 1080, 50L))
        assertNull(settler.observe(1440, 3120, 90L))
        assertEquals(CaptureSizeSettler.Size(1440, 3120), settler.flush(200L))
        assertNull(settler.observe(1080, 2400, 300L))
        assertNull(settler.flush(400L)) // inside minApplyGapMs
        assertEquals(CaptureSizeSettler.Size(1080, 2400), settler.flush(800L))
    }

    @Test fun invalidSizesAreIgnored() {
        val settler = CaptureSizeSettler(settleMs = 100L, minApplyGapMs = 100L)
        settler.reset(1080, 2400, 0L)
        assertNull(settler.observe(0, 1080, 50L))
        assertNull(settler.observe(1080, -1, 60L))
        assertNull(settler.pending())
    }
}
