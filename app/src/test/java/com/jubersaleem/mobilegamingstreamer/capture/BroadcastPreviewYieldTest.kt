package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level guard for render-owner priority during an intermittent broadcast
 * video stall. Preview is optional; live encoded output submission is not.
 */
class BroadcastPreviewYieldTest {
    @Test
    fun `preview yields when a broadcast output refused its handoff`() {
        assertFalse(BroadcastPreviewYield.shouldDrawPreview(
            nowNs = 5_000_000_000L, sessionEpochNs = 1_000_000_000L,
            idealPtsNs = 4_000_000_000L, allBroadcastSubmitted = false))
    }

    @Test
    fun `preview yields when render owner fell behind its ideal deadline`() {
        val idealPtsNs = 1_000_000_000L
        assertTrue(BroadcastPreviewYield.shouldDrawPreview(
            nowNs = 1_000_000_000L + BroadcastPreviewYield.MAX_LAG_NS,
            sessionEpochNs = 0L, idealPtsNs = idealPtsNs, allBroadcastSubmitted = true))
        assertFalse(BroadcastPreviewYield.shouldDrawPreview(
            nowNs = 1_000_000_000L + BroadcastPreviewYield.MAX_LAG_NS + 1L,
            sessionEpochNs = 0L, idealPtsNs = idealPtsNs, allBroadcastSubmitted = true))
    }

    @Test
    fun `healthy on-schedule broadcast keeps full display refresh preview`() {
        assertTrue(BroadcastPreviewYield.shouldDrawPreview(
            nowNs = 12_000_000L, sessionEpochNs = 5_000_000L,
            idealPtsNs = 6_000_000L, allBroadcastSubmitted = true))
    }
}
