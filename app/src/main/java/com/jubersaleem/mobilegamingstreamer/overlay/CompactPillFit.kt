package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * The compact pill's width rule, in one place.
 *
 * The pill is content-sized: its width is the measured row ([contentPx]).
 * That width is capped at the space the screen allows, which is the screen
 * minus [OverlayBarFit.SCREEN_MARGIN_DP] on each side. So on a narrow phone
 * the pill narrows to fit rather than running off the edge.
 *
 * Pure Kotlin, so the rule is unit-tested without Android.
 */
object CompactPillFit {

    fun widthPx(contentPx: Int, screenWidthPx: Int, density: Float): Int =
        minOf(contentPx.coerceAtLeast(0), OverlayBarFit.availablePx(screenWidthPx, density))
}
