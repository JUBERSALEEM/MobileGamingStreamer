package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar's width is decided from measured content and the screen, never a
 * fixed multiple of dp. These pin the decision rules.
 */
class OverlayBarFitTest {

    @Test
    fun availableWidthKeepsAMarginOnEachSide() {
        // 12dp each side at 3x density = 36px per side.
        assertEquals(1080 - 72, OverlayBarFit.availablePx(screenWidthPx = 1080, density = 3f))
    }

    @Test
    fun availableWidthNeverGoesNegative() {
        assertEquals(0, OverlayBarFit.availablePx(screenWidthPx = 10, density = 3f))
    }

    @Test
    fun expandedRowIsUsedOnlyWhenItFitsAtMinimumInfoWidth() {
        val choice = OverlayBarFit.choose(
            availablePx = 1000,
            expandedNeedPx = 900,
            expandedPrefPx = 1200,
            compactNeedPx = 500,
            compactPrefPx = 700
        )
        assertTrue(choice.expanded)
        assertTrue(choice.fits)
        // The preferred width is capped at the screen, never wider.
        assertEquals(1000, choice.widthPx)
    }

    @Test
    fun expandedRowUsesItsPreferredWidthWhenThereIsRoom() {
        val choice = OverlayBarFit.choose(
            availablePx = 1500,
            expandedNeedPx = 900,
            expandedPrefPx = 1200,
            compactNeedPx = 500,
            compactPrefPx = 700
        )
        assertTrue(choice.expanded)
        assertEquals(1200, choice.widthPx)
    }

    @Test
    fun compactRowIsUsedWhenExpandedWouldSqueezeTheInfoColumn() {
        val choice = OverlayBarFit.choose(
            availablePx = 800,
            expandedNeedPx = 900,
            expandedPrefPx = 1200,
            compactNeedPx = 500,
            compactPrefPx = 700
        )
        assertFalse(choice.expanded)
        assertTrue(choice.fits)
        assertEquals(700, choice.widthPx)
    }

    @Test
    fun whenNothingFitsTheBarTakesTheWholeAvailableWidth() {
        val choice = OverlayBarFit.choose(
            availablePx = 400,
            expandedNeedPx = 900,
            expandedPrefPx = 1200,
            compactNeedPx = 500,
            compactPrefPx = 700
        )
        assertFalse(choice.expanded)
        assertFalse(choice.fits)
        assertEquals(400, choice.widthPx)
    }

    @Test
    fun ruledOutExpandedRowNeverWins() {
        val choice = OverlayBarFit.choose(
            availablePx = 2000,
            expandedNeedPx = Int.MAX_VALUE,
            expandedPrefPx = 0,
            compactNeedPx = 500,
            compactPrefPx = 700
        )
        assertFalse(choice.expanded)
    }

    @Test
    fun theChosenWidthNeverExceedsTheScreen() {
        for (available in listOf(200, 500, 900, 1400)) {
            val choice = OverlayBarFit.choose(
                availablePx = available,
                expandedNeedPx = 900,
                expandedPrefPx = 1200,
                compactNeedPx = 500,
                compactPrefPx = 700
            )
            assertTrue("width ${choice.widthPx} > available $available", choice.widthPx <= available)
        }
    }

    @Test
    fun infoColumnBoundsAreDensityScaled() {
        assertEquals(LiveDashboardMetrics.INFO_MIN_DP * 2, OverlayBarFit.infoMinPx(2f))
        assertEquals(LiveDashboardMetrics.INFO_PREFERRED_EXPANDED_DP * 3, OverlayBarFit.infoPreferredPx(true, 3f))
        assertEquals(LiveDashboardMetrics.INFO_PREFERRED_COMPACT_DP * 3, OverlayBarFit.infoPreferredPx(false, 3f))
    }
}
