package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPublicationPolicyTest {
    /** Steady state: same epoch, same dims, LIVE — never worth a publish. */
    @Test fun unchangedLiveSessionIsNeverRepublished() {
        assertFalse(PreviewPublicationPolicy.stale(
            previousLive = true, previousWidth = 1280, previousHeight = 720,
            epochCurrent = true, width = 1280, height = 720))
    }
    /** A stale epoch is always worth publishing, even with identical dims. */
    @Test fun staleEpochAlwaysPublishes() {
        assertTrue(PreviewPublicationPolicy.stale(
            previousLive = true, previousWidth = 1280, previousHeight = 720,
            epochCurrent = false, width = 1280, height = 720))
    }
    /** A dims change (resize) is always worth publishing. */
    @Test fun dimsChangeAlwaysPublishes() {
        assertTrue(PreviewPublicationPolicy.stale(
            previousLive = true, previousWidth = 1280, previousHeight = 720,
            epochCurrent = true, width = 720, height = 1280))
        assertTrue(PreviewPublicationPolicy.stale(
            previousLive = true, previousWidth = 1280, previousHeight = 720,
            epochCurrent = true, width = 1280, height = 720 - 1))
    }
    /** A non-LIVE previous state is always worth publishing. */
    @Test fun nonLivePreviousAlwaysPublishes() {
        assertTrue(PreviewPublicationPolicy.stale(
            previousLive = false, previousWidth = 1280, previousHeight = 720,
            epochCurrent = true, width = 1280, height = 720))
    }
    /** First-ever publication (previous state is the empty Session) publishes. */
    @Test fun emptyPreviousAlwaysPublishes() {
        assertTrue(PreviewPublicationPolicy.stale(
            previousLive = false, previousWidth = 0, previousHeight = 0,
            epochCurrent = true, width = 1280, height = 720))
    }
}
