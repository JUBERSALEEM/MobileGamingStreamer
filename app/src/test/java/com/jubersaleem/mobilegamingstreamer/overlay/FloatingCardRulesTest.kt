package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

/** Collapse from the expanded card: where it folds to. */
class FloatingCardRulesTest {

    @Test
    fun collapseWhileLiveReturnsToThePill() {
        assertEquals(CollapseTarget.PILL, collapseTarget(liveOrStarting = true, pillAvailable = true))
    }

    @Test
    fun collapseWhileIdleReturnsToTheBubble() {
        assertEquals(CollapseTarget.BUBBLE, collapseTarget(liveOrStarting = false, pillAvailable = true))
    }

    @Test
    fun collapseNeverLeavesNothingOnScreen() {
        // No pill to return to: the bubble is the fallback, even while live.
        assertEquals(CollapseTarget.BUBBLE, collapseTarget(liveOrStarting = true, pillAvailable = false))
    }
}
