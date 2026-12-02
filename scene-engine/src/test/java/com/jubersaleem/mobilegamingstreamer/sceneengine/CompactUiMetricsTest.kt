package com.jubersaleem.mobilegamingstreamer.sceneengine

import org.junit.Assert.*
import org.junit.Test

class CompactUiMetricsTest {
    @Test fun spacingAndCornersAreModestAndMonotonic() {
        for (value in 0..80) {
            val v = value.toFloat()
            assertTrue(CompactUiMetrics.space(v) <= v)
            assertTrue(CompactUiMetrics.space(v) >= v * 0.7f)
            assertTrue(CompactUiMetrics.corner(v) <= v)
            assertTrue(CompactUiMetrics.space(v + 1) >= CompactUiMetrics.space(v))
        }
        assertEquals(16f, CompactUiMetrics.space(20f), 0f)
        assertEquals(22f, CompactUiMetrics.corner(28f), 0f)
    }
    @Test fun captionsStayReadableAndHierarchySurvives() {
        for (value in 8..12) assertEquals(value.toFloat(), CompactUiMetrics.text(value.toFloat()), 0f)
        for (value in 13..48) {
            assertTrue(CompactUiMetrics.text(value.toFloat()) >= value * 0.85f)
            assertTrue(CompactUiMetrics.text(value.toFloat()+1) >= CompactUiMetrics.text(value.toFloat()))
        }
        assertEquals(48f, CompactUiMetrics.MIN_TOUCH_DP, 0f)
        assertEquals(100, CompactUiMetrics.PRESS_MS)
    }
}
