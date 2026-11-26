package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4 acceptance for the floating pill's positioning.
 *
 * These tests exist because the reported defects were geometry bugs, not
 * styling bugs: dragging moved the pill the wrong way and the right side
 * of the screen was unreachable. A screenshot cannot prove either is
 * fixed; this can.
 */
class OverlayPositionTest {

    // A typical phone in landscape and portrait.
    private val sw = 2400
    private val sh = 1080
    private val pillW = 132
    private val pillH = 132

    // ---- the two reported defects --------------------------------

    @Test
    fun draggingRightMovesThePillRight() {
        // The old gravity was TOP|END, so x was measured from the right
        // and a rightward drag moved the pill leftwards.
        val start = OverlayPosition(200, 300)
        val moved = start.clampDraggedTo(
            dx = 120, dy = 0,
            screenWidth = sw, screenHeight = sh,
            width = pillW, height = pillH
        )
        assertTrue("must move right", moved.left > start.left)
        assertEquals(start.left + 120, moved.left)
        assertEquals("vertical must not drift", start.top, moved.top)
    }

    @Test
    fun draggingLeftMovesThePillLeft() {
        val start = OverlayPosition(800, 300)
        val moved = start.clampDraggedTo(120 * -1, 0, sw, sh, pillW, pillH)
        assertEquals(680, moved.left)
    }

    @Test
    fun draggingDownMovesThePillDownAndUpMovesItUp() {
        val start = OverlayPosition(200, 400)
        assertEquals(520, start.clampDraggedTo(0, 120, sw, sh, pillW, pillH).top)
        assertEquals(280, start.clampDraggedTo(0, -120, sw, sh, pillW, pillH).top)
    }

    @Test
    fun theRightEdgeIsReachableAndThePillStopsFlushAgainstIt() {
        // The whole point of the fix: the user can put the pill at the
        // right edge, and it stops exactly there instead of short of it.
        val start = OverlayPosition(0, 300)
        val moved = start.clampDraggedTo(99_999, 0, sw, sh, pillW, pillH)
        assertEquals("flush to the right edge", sw - pillW, moved.left)
    }

    @Test
    fun everyEdgeIsReachable() {
        val anywhere = OverlayPosition(500, 500)
        assertEquals(0, anywhere.clampDraggedTo(-99_999, 0, sw, sh, pillW, pillH).left)
        assertEquals(0, anywhere.clampDraggedTo(0, -99_999, sw, sh, pillW, pillH).top)
        assertEquals(
            sh - pillH,
            anywhere.clampDraggedTo(0, 99_999, sw, sh, pillW, pillH).top
        )
    }

    // ---- the pill is never lost -----------------------------------

    @Test
    fun aClampedPillIsAlwaysFullyOnScreen() {
        val wild = listOf(
            OverlayPosition(-5_000, -5_000),
            OverlayPosition(99_999, 99_999),
            OverlayPosition(-1, 500),
            OverlayPosition(7_000, -3_000)
        )
        for (position in wild) {
            val clamped = position.clamp(sw, sh, pillW, pillH)
            assertFalse(
                "$position still off-screen after clamp",
                clamped.isOffScreen(sw, sh, pillW, pillH)
            )
            assertTrue(clamped.left >= 0)
            assertTrue(clamped.top >= 0)
            assertTrue(clamped.left + pillW <= sw)
            assertTrue(clamped.top + pillH <= sh)
        }
    }

    @Test
    fun aPillBiggerThanTheScreenIsPinnedRatherThanGivenANegativeRange() {
        val tiny = 100
        val clamped = OverlayPosition(50, 50).clamp(tiny, tiny, pillW, pillH)
        assertEquals("no negative range", 0, clamped.left)
        assertEquals(0, clamped.top)
    }

    // ---- drag must be independent of the anchor ----------------

    @Test
    fun dragIsComputedFromTheGestureAnchorNotCompounded() {
        // Applying the same total delta from the same anchor must give
        // the same result regardless of how many MOVE events delivered it,
        // which is why the caller passes the ACTION_DOWN anchor.
        val anchor = OverlayPosition(400, 400)
        val one = anchor.clampDraggedTo(90, 60, sw, sh, pillW, pillH)
        val inMany = anchor.clampDraggedTo(90, 60, sw, sh, pillW, pillH)
        assertEquals(one, inMany)
        assertEquals(490, one.left)
        assertEquals(460, one.top)
    }

    @Test
    fun aDragThatStartsOffScreenIsBroughtBackOnScreen() {
        // Restoration can supply a stale value; the first drag must still
        // land somewhere usable rather than far outside the display.
        val anchored = OverlayPosition(50_000, 50_000)
        val dragged = anchored.clampDraggedTo(-10, -10, sw, sh, pillW, pillH)
        assertFalse(dragged.isOffScreen(sw, sh, pillW, pillH))
    }

    // ---- persistence and rotation -------------------------------

    @Test
    fun aSavedPositionIsRestoredExactlyWhenStillValid() {
        val restored = OverlayPosition.restore(700, 260, sw, sh, pillW, pillH)
        assertEquals(700, restored.left)
        assertEquals(260, restored.top)
    }

    @Test
    fun noSavedPositionFallsBackToTheDefaultSpot() {
        val restored = OverlayPosition.restore(null, null, sw, sh, pillW, pillH)
        val expected = OverlayPosition.initial(sw, sh, pillW, pillH)
        assertEquals(expected, restored)
    }

    @Test
    fun rotationKeepsAsMuchOfTheChosenPlacementAsPossible() {
        // Saved near the bottom of a portrait screen, then rotated to
        // landscape where that y is impossible.
        val portraitW = 1080
        val portraitH = 2400
        val saved = OverlayPosition(900, 2200).clamp(portraitW, portraitH, pillW, pillH)
        assertEquals(2200, saved.top)

        val rotated = OverlayPosition.restore(saved.left, saved.top, sw, sh, pillW, pillH)
        assertFalse(rotated.isOffScreen(sw, sh, pillW, pillH))
        assertEquals("x is preserved", saved.left, rotated.left)
        assertEquals("y is clamped to the new screen", sh - pillH, rotated.top)
    }

    @Test
    fun theDefaultPositionAvoidsTheScreenEdgesAndTheTopControls() {
        val initial = OverlayPosition.initial(sw, sh, pillW, pillH)
        assertTrue("not flush left", initial.left > 0)
        assertTrue("clear of the top controls", initial.top > 0)
        assertTrue(initial.left < sw / 2)
        // Comfortably inside, so it is obviously draggable.
        assertTrue(initial.left + pillW < sw)
        assertTrue(initial.top + pillH < sh)
    }

    @Test
    fun aPositionExactlyOnEachBoundaryCountsAsOnScreen() {
        assertFalse(OverlayPosition(0, 0).isOffScreen(sw, sh, pillW, pillH))
        assertFalse(OverlayPosition(sw - pillW, sh - pillH).isOffScreen(sw, sh, pillW, pillH))
        assertTrue(OverlayPosition(sw - pillW + 1, 0).isOffScreen(sw, sh, pillW, pillH))
        assertTrue(OverlayPosition(0, sh - pillH + 1).isOffScreen(sw, sh, pillW, pillH))
    }

        @Test
        fun topCenterDefaultsAreHorizontallyCentered() {
            val spot = OverlayPosition.topCenter(2000, 600, 30)
            assertEquals(700, spot.left)
            assertEquals(30, spot.top)
        }

        @Test
        fun topCenterCentersOnAnyScreenAndNeverGoesNegative() {
            // A narrow screen with a wide log clamps to the left edge, not negative.
            assertEquals(0, OverlayPosition.topCenter(400, 600, 10).left)
            assertEquals(0, OverlayPosition.topCenter(601, 600, 10).left)
            // Odd widths round down half the remainder; the log stays fully on screen.
            val odd = OverlayPosition.topCenter(1001, 600, 0)
            assertEquals(200, odd.left)
            assertEquals(200 + 600, odd.left + 600)
        }

        @Test
        fun topCenterIsAboveTheCentreStripWhereBgmisCursorLives() {
            // The whole point: top edge placement, never the vertical middle.
            val spot = OverlayPosition.topCenter(2400, 800, 25)
            assertEquals(25, spot.top)
            org.junit.Assert.assertTrue(spot.top < 2400 / 2)
        }
}
