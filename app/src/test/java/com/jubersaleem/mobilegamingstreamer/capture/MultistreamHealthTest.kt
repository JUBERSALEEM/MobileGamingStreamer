package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Measured-FPS vs correct target per group — honest classification, identity
 * fencing, backpressure and aggregate composition.
 */
class MultistreamHealthTest {

    private fun window(
        generation: Long = 5L,
        config: String = "1080x1920@60",
        target: Int = 60,
        windowMs: Long = 2_000L,
        frames: Long = 110L,
        measuredAtMs: Long = 100_000L
    ) = GroupHealthWindow("g1", config, target, generation, windowMs, frames, measuredAtMs)

    @Test fun sustainedMeasuredWindowAtOrAbove90PercentIsHealthy() {
        val w = window(frames = 108L, windowMs = 2_000L) // 54 FPS = 90% of 60
        assertEquals(GroupHealth.HEALTHY, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun measuredWindowBelow60PercentIsCritical() {
        val w = window(frames = 40L, windowMs = 2_000L) // 20 FPS = 33% of 60
        assertEquals(GroupHealth.CRITICAL, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun measuredWindowBetween50And60PercentIsConstrained() {
        val w = window(frames = 66L, windowMs = 2_000L) // 33 FPS = 55.0%
        assertEquals(GroupHealth.CONSTRAINED, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun measuredWindowBetween60And90PercentIsObserving() {
        val w = window(frames = 80L, windowMs = 2_000L) // 40 FPS = 66.7%
        assertEquals(GroupHealth.OBSERVING, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun measuredWindowBelow90PercentButNotSustainedIsNotHealthy() {
        // 90%+ ratio but window < MIN_HEALTHY_WINDOW (1.5s) → OBSERVING, not HEALTHY
        val w = window(frames = 60L, windowMs = 1_100L) // 54.5 FPS = 90.8%, but 1.1s is not sustained
        assertEquals(GroupHealth.OBSERVING, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun backpressureIsNeverHealthy() {
        val w = window(frames = 110L, windowMs = 2_000L)
        val healthy = MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L, backpressured = false)
        assertEquals(GroupHealth.HEALTHY, healthy)
        val backpressured = MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L, backpressured = true)
        assertEquals(GroupHealth.CONSTRAINED, backpressured)
    }

    @Test fun wrongGenerationIsUnknownNeverHealthy() {
        val w = window(generation = 5L)
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 6L))
    }

    @Test fun wrongConfigKeyIsUnknownNeverHealthy() {
        val w = window(config = "1080x1920@60")
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(w, 100_000L, "720x1280@30", 5L))
    }

    @Test fun zeroGenerationIsUnknownNeverHealthy() {
        val w = window(generation = 0L)
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 0L))
    }

    @Test fun staleWindowIsStaleNeverHealthy() {
        val w = window(measuredAtMs = 100_000L - 30_000L)
        assertEquals(GroupHealth.STALE, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun futureWindowIsUnknown() {
        val w = window(measuredAtMs = 100_000L + 5_000L)
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun terminalFailedMemberIsFailed() {
        val w = window()
        assertEquals(GroupHealth.FAILED, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L, memberFailed = true))
    }

    @Test fun noWindowIsUnknown() {
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(null, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun zeroFrameWindowIsUnknown() {
        val w = window(frames = 0L)
        assertEquals(GroupHealth.UNKNOWN, MultistreamHealth.classify(w, 100_000L, "1080x1920@60", 5L))
    }

    @Test fun aggregateCountsCategoriesExplicitly() {
        val agg = MultistreamHealth.aggregate(listOf(
            GroupHealth.HEALTHY, GroupHealth.HEALTHY, GroupHealth.OBSERVING, GroupHealth.CONSTRAINED,
            GroupHealth.CRITICAL, GroupHealth.STALE, GroupHealth.FAILED, GroupHealth.UNKNOWN
        ))
        assertEquals(2, agg.healthyCount)
        assertEquals(3, agg.degradedCount)
        assertEquals(1, agg.staleCount)
        assertEquals(1, agg.failedCount)
        assertEquals(1, agg.unmeasuredCount)
        assertEquals(8, agg.groupCount)
        assertTrue(agg.hasHealthyGroup)
        assertEquals(2.0 / 5.0, agg.healthyFraction, 0.0001)
    }

    @Test fun aggregateWithNoHealthyGroupDoesNotClaimHealthy() {
        val agg = MultistreamHealth.aggregate(listOf(GroupHealth.FAILED, GroupHealth.STALE, GroupHealth.UNKNOWN))
        assertFalse(agg.hasHealthyGroup)
        assertEquals(0.0, agg.healthyFraction, 0.0001)
    }

    @Test fun ratioIsMeasuredFpsOverTarget() {
        val w = window(target = 60, frames = 108L, windowMs = 2_000L)
        assertEquals(54.0 / 60.0, w.ratio, 0.0001)
    }

    @Test fun groupHealthWindowMeasuresFpsFromFrames() {
        val w = window(frames = 50L, windowMs = 2_000L)
        assertEquals(25, w.measuredFps)
        assertEquals(25.0 / 60.0, w.ratio, 0.0001)
    }
}
