package com.jubersaleem.mobilegamingstreamer.overlay

import kotlin.math.roundToInt

/**
 * Screen-margin arithmetic for the floating pill and card.
 *
 * The pill's width itself is the measured content ([CompactPillFit]). This
 * object only supplies the usable width: the screen minus a margin on each side,
 * so a pill never touches or runs off a screen edge.
 */
object OverlayBarFit {

    /** Margin kept clear on each side of the screen, in dp. */
    const val SCREEN_MARGIN_DP = 12

    /** Width the bar may use on a screen of [screenWidthPx] at [density]. */
    fun availablePx(screenWidthPx: Int, density: Float): Int {
        val margin = (SCREEN_MARGIN_DP * density).roundToInt()
        return (screenWidthPx - 2 * margin).coerceAtLeast(0)
    }
}
