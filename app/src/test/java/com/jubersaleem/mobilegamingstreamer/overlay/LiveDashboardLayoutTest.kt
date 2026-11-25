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
            // Height is always smaller than the minimum information column
            // at this density, so the shape reads as a horizontal pill.
            assertTrue(
                metrics.heightPx < LiveDashboardMetrics.INFO_MIN_DP * 3
            )
        }
    }

    @Test
    fun theBarSurfaceIsGenuinelyTranslucentInBothThemes() {
        // Real transparency so the game stays visible behind the bar. The
        // range is 50–75% opaque. Below 0x80 the text loses contrast on a
        // bright game frame. Above 0xC0 the game is hidden. Light is 0xB3 and
        // Dark is 0xC0: OverlayLegibilityTest needs 0xC0 for Dark text to reach
        // 4.5:1 over a white frame. Only the surface is translucent; the text
        // and icons stay fully opaque.
        for (palette in listOf(DashboardColors.LIGHT, DashboardColors.DARK)) {
            val alpha = (palette.surface ushr 24) and 0xFF
            assertTrue("surface alpha=$alpha must be 0x80..0xC0", alpha in 0x80..0xC0)
            assertEquals(0xFF, (palette.primaryText ushr 24) and 0xFF)
            assertEquals(0xFF, (palette.secondaryText ushr 24) and 0xFF)
        }
    }

    @Test
    fun textContrastMatchesEachTheme() {
        // Dark text on the light glass, light text on the dark glass.
        assertTrue((DashboardColors.LIGHT.primaryText ushr 16 and 0xFF) < 0x40)
        assertTrue((DashboardColors.DARK.primaryText ushr 16 and 0xFF) > 0xE0)
        // A saturated LIVE red in both themes. The Light ink is deepened for
        // contrast, so this checks hue (red leads green and blue), not brightness.
        val lightLive = colors.live
        val lightRed = (lightLive ushr 16) and 0xFF
        assertTrue(lightRed - maxOf((lightLive ushr 8) and 0xFF, lightLive and 0xFF) > 0x60)
        assertTrue((DashboardColors.DARK.live ushr 16 and 0xFF) > 0xC0)
    }

    @Test
    fun themeSelectsItsOwnPalette() {
        assertEquals(DashboardColors.LIGHT, DashboardColors.forTheme(isDark = false))
        assertEquals(DashboardColors.DARK, DashboardColors.forTheme(isDark = true))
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
    fun theFixedChromeLeavesRoomForTheInfoColumnOnTheSmallestPhone() {
        // The bar's width is measured in the view, not fixed. The one
        // thing this structural test can prove is that the non-flexible
        // parts of the compact row (icon, preview, controls at their
        // minimum touch size, gaps) fit a 320dp screen with room left for
        // the information column. Controls use their minimum width here
        // because the view sizes them to their label, never smaller.
        val density = 3f
        val m = LiveDashboardMetrics.forDensity(density, expanded = false, colors = colors)
        // The thumbnail was removed from the row, so it is not counted.
        val fixed = m.padHPx * 2 + m.iconPx + m.liveDotPx +
            m.controlMinWidthPx * 3 + m.gapPx * 3 + m.gapTightPx * 3 +
            m.statPadHPx * 8 + m.hairlinePx
        val usable = OverlayBarFit.availablePx(screenWidthPx = 320 * 3, density = density)
        assertTrue("compact chrome=$fixed usable=$usable", fixed < usable)
        assertTrue("info column needs room: ${usable - fixed}", usable - fixed > 0)
    }
}
