package com.jubersaleem.mobilegamingstreamer.overlay

import kotlin.math.roundToInt

/**
 * Pure sizing decisions for the single-row floating bar.
 *
 * The Android side measures the real row (see [LiveDashboardView]) and
 * passes the numbers here. Keeping the decision pure makes the rules
 * unit-testable without a device:
 *
 * - the bar is never wider than the screen minus a margin on each side;
 * - the expanded row is used only when its content fits at its minimum
 *   information-column width; otherwise the compact row is used;
 * - when even the compact row does not fit, the bar takes the whole
 *   available width (the information column absorbs the difference).
 */
object OverlayBarFit {

    /** Margin kept clear on each side of the screen, in dp. */
    const val SCREEN_MARGIN_DP = 12

    data class Choice(
        val expanded: Boolean,
        val widthPx: Int,
        /** False only when even the compact row is wider than the screen. */
        val fits: Boolean
    )

    /** Width the bar may use on a screen of [screenWidthPx] at [density]. */
    fun availablePx(screenWidthPx: Int, density: Float): Int {
        val margin = (SCREEN_MARGIN_DP * density).roundToInt()
        return (screenWidthPx - 2 * margin).coerceAtLeast(0)
    }

    /**
     * Choose the row and its window width.
     *
     * @param expandedNeedPx width the expanded row needs with its
     *   information column at minimum (use [Int.MAX_VALUE] to rule it out)
     * @param expandedPrefPx width the expanded row wants with its
     *   information column at its preferred width
     * @param compactNeedPx / [compactPrefPx] the same for the compact row
     */
    fun choose(
        availablePx: Int,
        expandedNeedPx: Int,
        expandedPrefPx: Int,
        compactNeedPx: Int,
        compactPrefPx: Int
    ): Choice = when {
        expandedNeedPx <= availablePx ->
            Choice(expanded = true, widthPx = minOf(expandedPrefPx, availablePx), fits = true)
        compactNeedPx <= availablePx ->
            Choice(expanded = false, widthPx = minOf(compactPrefPx, availablePx), fits = true)
        else ->
            Choice(expanded = false, widthPx = availablePx, fits = false)
    }

    /** Information-column width in px for the given mode and density. */
    fun infoMinPx(density: Float): Int = (LiveDashboardMetrics.INFO_MIN_DP * density).roundToInt()

    fun infoPreferredPx(expanded: Boolean, density: Float): Int =
        ((if (expanded) LiveDashboardMetrics.INFO_PREFERRED_EXPANDED_DP
        else LiveDashboardMetrics.INFO_PREFERRED_COMPACT_DP) * density).roundToInt()
}
