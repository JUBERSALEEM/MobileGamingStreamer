package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * Phase 4: where the floating pill sits, in plain left/top screen pixels.
 *
 * ## Why this is its own type
 *
 * The previous implementation stored offsets against
 * `Gravity.TOP or Gravity.END`, which measures `x` from the **right**
 * edge, and then clamped that offset as though it were measured from the
 * left. Two consequences, both reported by the user:
 *
 * - dragging rightwards moved the pill leftwards;
 * - the pill could never usefully reach the right side, because the clamp
 *   fought the gravity.
 *
 * Everything here is therefore expressed in one unambiguous frame:
 * `left`/`top` in screen pixels from the top-left, exactly as
 * `View.getLocationOnScreen` reports. The WindowManager gravity is set to
 * `TOP or START` so the stored numbers ARE the offsets — no sign
 * flipping, no mirrored clamp.
 *
 * Pure Kotlin: no Android types, so drag maths and persistence are unit
 * tested instead of hand-tested on a device.
 */
data class OverlayPosition(val left: Int, val top: Int) {

    /**
     * Clamp inside a screen of [screenWidth] × [screenHeight] with a
     * pill of [width] × [height].
     *
     * Guarantees the whole pill stays reachable: it can touch an edge but
     * never cross it, so it can always be grabbed again. Handles the
     * degenerate case where the pill is larger than the screen by pinning
     * it to the origin rather than producing a negative range.
     */
    fun clamp(screenWidth: Int, screenHeight: Int, width: Int, height: Int): OverlayPosition {
        val maxLeft = (screenWidth - width).coerceAtLeast(0)
        val maxTop = (screenHeight - height).coerceAtLeast(0)
        return OverlayPosition(
            left = left.coerceIn(0, maxLeft),
            top = top.coerceIn(0, maxTop)
        )
    }

    /**
     * Apply one drag delta accumulated since ACTION_DOWN.
     *
     * [startLeft]/[startTop] are the pill's position when the gesture
     * began, so the movement is always computed from the anchor and never
     * compounds rounding error frame by frame.
     */
    fun clampDraggedTo(
        dx: Int,
        dy: Int,
        screenWidth: Int,
        screenHeight: Int,
        width: Int,
        height: Int
    ): OverlayPosition = OverlayPosition(left + dx, top + dy)
        .clamp(screenWidth, screenHeight, width, height)

    /** True when this position would be off-screen for the given display. */
    fun isOffScreen(screenWidth: Int, screenHeight: Int, width: Int, height: Int): Boolean {
        val maxLeft = (screenWidth - width).coerceAtLeast(0)
        val maxTop = (screenHeight - height).coerceAtLeast(0)
        return left !in 0..maxLeft || top !in 0..maxTop
    }

    companion object {
        /**
         * The pill's first-run position: upper-left, clear of the usual
         * thumb zone and of the game's own controls at the screen top.
         */
        fun initial(screenWidth: Int, screenHeight: Int, width: Int, height: Int): OverlayPosition =
            OverlayPosition(
                left = (screenWidth * DEFAULT_LEFT_FRACTION).toInt(),
                top = (screenHeight * DEFAULT_TOP_FRACTION).toInt()
            ).clamp(screenWidth, screenHeight, width, height)

        /**
         * Bring a restored position back onto the current display.
         *
         * Rotation and display changes move the boundaries, so a position
         * saved in portrait can be impossible in landscape. It is clamped
         * rather than discarded, so the user keeps as much of their
         * chosen placement as the new screen allows.
         */
        fun restore(
            savedLeft: Int?,
            savedTop: Int?,
            screenWidth: Int,
            screenHeight: Int,
            width: Int,
            height: Int
        ): OverlayPosition {
            if (savedLeft == null || savedTop == null) {
                return initial(screenWidth, screenHeight, width, height)
            }
            return OverlayPosition(savedLeft, savedTop)
                .clamp(screenWidth, screenHeight, width, height)
        }

        /**
         * Horizontally-centered at [topPx] from the top edge: the floating
         * chat log's default. Top-center is the one BGMI-landscape zone
         * clear of the HUD's fixed furniture — the minimap owns the
         * top-left, the kill feed the top-right, the thumb zones the
         * bottom corners, and the moving aim cursor lives around the
         * screen centre BELOW this strip — while keeping the log on the
         * natural eye-line.
         */
        fun topCenter(screenWidth: Int, width: Int, topPx: Int): OverlayPosition {
            val maxLeft = (screenWidth - width).coerceAtLeast(0)
            return OverlayPosition(
                left = ((screenWidth - width) / 2).coerceIn(0, maxLeft),
                top = topPx.coerceAtLeast(0)
            )
        }

        /** Fraction of screen width used for the first-run left edge. */
        const val DEFAULT_LEFT_FRACTION = 0.04f

        /** Fraction of screen height used for the first-run top edge. */
        const val DEFAULT_TOP_FRACTION = 0.22f
    }
}
