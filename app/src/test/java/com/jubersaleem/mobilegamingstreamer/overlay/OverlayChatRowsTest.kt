package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Incremental message-row arithmetic. When the rendered window is an
 * interior slice of the incoming window (the common case), the overlay
 * must only remove the dropped head rows and append the new tail rows;
 * anything else forces a rebuild.
 */
class OverlayChatRowsTest {
    @Test fun identicalWindowsNeedNoDrop() {
        val window = listOf("YT:1", "YT:2", "TW:3")
        assertEquals(0, OverlayChatRows.shift(window, window.toList()))
    }

    @Test fun growingWindowAppendsFromTheTail() {
        val old = listOf("YT:1", "YT:2")
        val new = listOf("YT:1", "YT:2", "YT:3", "TW:4")
        assertEquals(0, OverlayChatRows.shift(old, new))
        // rows to mount: new.drop(old.size) = ["YT:3", "TW:4"]
        assertEquals(2, new.drop(old.size).size)
    }

    @Test fun oneRowTailAppendKeepsTheExistingRows() {
        val old = listOf("YT:1", "YT:2")
        val new = listOf("YT:1", "YT:2", "YT:3")
        val shift = OverlayChatRows.shift(old, new)
        assertEquals(0, shift)
        assertEquals(1, new.drop(old.size - shift!!).size)
    }

    @Test fun fullWindowShiftRemovesHeadAndAppendsTail() {
        // Steady-state overlay: ring grows; window stays full (30 rows).
        val old = (1..30).map { "YT:$it" }
        val new = (2..31).map { "YT:$it" }
        val shift = OverlayChatRows.shift(old, new)
        assertEquals(1, shift)
        val remaining = old.size - shift!!
        assertEquals(29, remaining)
        assertEquals(listOf("YT:31"), new.drop(remaining))
    }

    @Test fun twoRowShiftWrapsAroundTheRing() {
        val old = (1..30).map { "YT:$it" }
        val new = (3..32).map { "YT:$it" }
        val shift = OverlayChatRows.shift(old, new)
        assertEquals(2, shift)
        val remaining = old.size - shift!!
        assertEquals(28, remaining)
        assertEquals(listOf("YT:31", "YT:32"), new.drop(remaining))
    }

    @Test fun interiorMismatchForcesRebuild() {
        // No prefix/interior of old appears inside the new window.
        val old = listOf("YT:2", "YT:1", "YT:3")
        val new = listOf("YT:1", "YT:2", "YT:3")
        assertNull(OverlayChatRows.shift(old, new))
    }

    @Test fun rotationIsStillAnInteriorMatch() {
        // The sliding window only cares about order: rotation by one is
        // the same rows, so it is a safe shift, not a rebuild.
        val old = listOf("YT:1", "YT:2", "YT:3")
        val new = listOf("YT:2", "YT:3", "YT:1")
        assertEquals(1, OverlayChatRows.shift(old, new))
    }

    @Test fun windowThatShrinksToEmptyForcesRebuild() {
        val old = listOf("YT:1", "YT:2", "YT:3")
        val new = emptyList<String>()
        assertNull(OverlayChatRows.shift(old, new))
    }

    @Test fun emptyRenderedWindowAppendsEverything() {
        assertEquals(0, OverlayChatRows.shift(emptyList(), listOf("YT:1")))
    }

    @Test fun shrankWindowCanMatchTheTailInterior() {
        val old = listOf("YT:1", "YT:2", "YT:3")
        val new = listOf("YT:2", "YT:3")
        assertEquals(1, OverlayChatRows.shift(old, new))
    }

    @Test fun appendPreservesIdentityForHonestChangeDetection() {
        // Caller guards identical windows separately; shift() is only ever
        // called with new != old, but it must still not misidentify a strict
        // extension as a shift of 0 with a bogus interior match.
        val old = listOf("YT:1", "YT:2")
        val new = listOf("TW:9", "YT:1", "YT:2")
        assertNull(OverlayChatRows.shift(old, new))
    }
}
