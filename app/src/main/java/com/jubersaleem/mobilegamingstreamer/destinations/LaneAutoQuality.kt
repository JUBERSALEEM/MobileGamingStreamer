package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState

/**
 * Automatic quality for an orientation, used when a destination's
 * Landscape / Portrait switch changes on the Stream tab, so the user never
 * picks a resolution for it.
 *
 * Landscape uses 1440p60 only when the device's encoder pre-check reports it
 * as supported; otherwise it uses 1080p60. Portrait is 1080x1920 at 60 fps,
 * the vertical output spec. Nothing is lowered silently: the chosen values
 * are visible in the advanced per-destination editor.
 */
object LaneAutoQuality {
    const val LANDSCAPE_TOP = "1440p"
    const val BASE = "1080p"
    const val FPS = 60

    /** Returns (quality, fps) for the orientation. [stateOf] reads the pre-check. */
    fun forOrientation(portrait: Boolean, stateOf: (String, Int) -> CapabilityState): Pair<String, Int> =
        when {
            portrait -> BASE to FPS
            stateOf(LANDSCAPE_TOP, FPS) == CapabilityState.SUPPORTED -> LANDSCAPE_TOP to FPS
            else -> BASE to FPS
        }
}
