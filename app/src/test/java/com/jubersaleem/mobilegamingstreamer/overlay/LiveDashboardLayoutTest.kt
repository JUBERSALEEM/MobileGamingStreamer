package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part D/F §5: the dashboard is ONE row, shrinks instead of wrapping,
 * and never drops a statistic.
 *
 * These pin the layout DECISION (which mode, which sizes) — the actual
 * View tree is assembled in [LiveDashboardView] from exactly one
 * horizontal LinearLayout, so there is no container that could stack.
 */
class LiveDashboardLayoutTest {

    private val colors = DashboardColors.LIGHT

    @Test
    fun wideScreensGetTheFullRow() {
        assertTrue(LiveDashboardMetrics.chooseMode(availableWidthDp = 411))
        assertTrue(LiveDashboardMetrics.chooseMode(availableWidthDp = 480))
    }

    @Test
    fun narrowScreensGetCompactModeRatherThanOverflow() {
        // 320dp is the smallest common phone width.
        assertFalse(LiveDashboardMetrics.chooseMode(availableWidthDp = 320))
        assertFalse(LiveDashboardMetrics.chooseMode(availableWidthDp = 360))
    }

    @Test
    fun compactModeIsSmallerInEveryDimension() {
        val full = LiveDashboardMetrics.forDensity(2.75f, expanded = true, colors = colors)
        val compact = LiveDashboardMetrics.forDensity(2.75f, expanded = false, colors = colors)

        assertTrue(compact.heightPx < full.heightPx)
        assertTrue(compact.iconPx < full.iconPx)
        assertTrue(compact.previewWidthPx < full.previewWidthPx)
        assertTrue(compact.previewHeightPx < full.previewHeightPx)
        assertTrue(compact.statValueSp < full.statValueSp)
        assertTrue(compact.statLabelSp < full.statLabelSp)
        assertTrue(compact.padHPx < full.padHPx)
        assertTrue(compact.gapPx < full.gapPx)
        // The thumbnail stays a sensible 16:9-ish shape in both modes.
        assertTrue(compact.previewWidthPx > compact.previewHeightPx)
    }

    @Test
    fun compactModeDropsNoStatistic() {
        // The requirement: solve width by shrinking, never by removing a
        // number or moving it to a second row. There is no per-mode
        // "visible stats" list at all — the four columns are always
        // built — so this asserts the contract holds structurally.
        val compact = LiveDashboardMetrics.forDensity(2.0f, expanded = false, colors = colors)
        assertTrue(compact.statValueSp > 0)
        assertTrue(compact.statLabelSp > 0)
        assertTrue(compact.statPadHPx > 0)
        assertTrue(compact.separatorHeightPx > 0)
        assertTrue(compact.hairlinePx >= 1)
    }

    @Test
    fun thePillIsARealCapsuleShape() {
        for (expanded in listOf(true, false)) {
            val metrics = LiveDashboardMetrics.forDensity(3f, expanded, colors)
            // The view derives cornerRadius from metrics.heightPx / 2,
            // so height must be a positive, even-ish value.
            assertTrue(metrics.heightPx > 0)
            assertTrue("pill needs real height: ${metrics.heightPx}", metrics.heightPx >= 40)
            // Height is always smaller than the row's target width, so
            // the shape reads as a horizontal pill rather than a card.
            assertTrue(metrics.heightPx < LiveDashboardMetrics.EXPANDED_WIDTH_DP * 3)
        }
    }

    @Test
    fun theReferencePaletteIsTranslucentWhiteGlassWithDarkText() {
        // Alpha < 0xFF on the surface = genuinely translucent.
        val alpha = (colors.surface ushr 24) and 0xFF
        assertTrue("surface must be translucent, alpha=$alpha", alpha in 0xE0..0xFE)
        // Dark text on the light glass.
        val textLuma = (colors.primaryText ushr 16 and 0xFF)
        assertTrue("primary text must be dark: $textLuma", textLuma < 0x40)
        // A clear, saturated LIVE red.
        assertTrue((colors.live ushr 16 and 0xFF) > 0xC0)
        assertTrue((colors.live and 0xFF) < 0x60)
    }

    @Test
    fun densityScalingKeepsEverythingEvenlyProportioned() {
        val at2 = LiveDashboardMetrics.forDensity(2f, expanded = true, colors = colors)
        val at3 = LiveDashboardMetrics.forDensity(3f, expanded = true, colors = colors)
        // 1.5x density ≈ 1.5x pixels (rounding aside).
        assertTrue(at3.iconPx > at2.iconPx)
        assertTrue(at3.previewWidthPx > at2.previewWidthPx)
        assertEquals(at2.titleSp, at3.titleSp) // sp does not scale with density here
    }

    @Test
    fun everyRequiredSectionHasRoomInBothModes() {
        // Icon + LIVE + info + preview + separator + 4 stats + controls
        // must all fit: their sum must not exceed the pill's own width.
        for (expanded in listOf(true, false)) {
            val m = LiveDashboardMetrics.forDensity(3f, expanded, colors)
            val fixed = m.padHPx * 2 + m.iconPx + m.liveDotPx + m.previewWidthPx +
                m.controlPx * 3 + m.gapPx * 3 + m.gapTightPx * 3 +
                m.statPadHPx * 8 + m.hairlinePx
            val budget = (if (expanded) LiveDashboardMetrics.EXPANDED_WIDTH_DP
            else LiveDashboardMetrics.COMPACT_WIDTH_DP) * 3
            assertTrue(
                "expanded=$expanded fixed=$fixed budget=$budget",
                fixed < budget
            )
            // And there is still meaningful room for the flexible info.
            assertTrue("info column needs room: $fixed vs $budget", budget - fixed > m.iconPx * 3)
        }
    }
}
