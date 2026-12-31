package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.abs

/**
 * Pure policy for deciding when Android's captured-content size really requires
 * destroying and recreating the capture BufferQueue.
 *
 * Portrait flashing root cause: `VirtualDisplay.setSurface(null)` -> new
 * `SurfaceTexture` -> `VirtualDisplay.resize` -> `setSurface` detaches the
 * producer that Android is mirroring. That blinks the phone's capture surface
 * AND inserts a black/blank gap into every live output. Android 34+
 * `onCapturedContentResize` emits small same-orientation bounds changes as the
 * status/navigation bars and system insets settle; each exact-pixel inequality
 * previously triggered that destructive cycle on ALL outputs at once.
 *
 * The GL capture path samples the OES texture in normalized UV fractions and
 * the encoder canvas comes from each destination profile, not from the capture
 * display size. A small same-orientation change therefore needs NO surface
 * rebind: keeping the attached VirtualDisplay/SurfaceTexture yields identical
 * framing with zero producer detach. A real orientation flip or a larger bounds
 * change still rebinds once, so the freshness deadline and framing remain
 * authoritative and no pre-resize buffer is ever presented as a new frame.
 */
internal object CaptureSizePolicy {
    /** Per-axis tolerance for same-orientation system-inset settling (fraction). */
    const val MAX_AXIS_DRIFT = 0.08f

    /**
     * True when the change is large enough, or flips orientation, that the
     * VirtualDisplay must be resized with a fresh capture queue.
     */
    fun requiresSurfaceRebind(
        currentWidth: Int,
        currentHeight: Int,
        nextWidth: Int,
        nextHeight: Int
    ): Boolean {
        if (nextWidth <= 0 || nextHeight <= 0) return false
        if (currentWidth <= 0 || currentHeight <= 0) return true
        val currentLandscape = currentWidth > currentHeight
        val nextLandscape = nextWidth > nextHeight
        // Portrait <-> landscape always needs a real rebind, even when the two
        // edge lengths happen to be similar (e.g. square-ish split screen).
        if (currentLandscape != nextLandscape) return true
        val widthDrift = abs(nextWidth - currentWidth).toFloat() / currentWidth
        val heightDrift = abs(nextHeight - currentHeight).toFloat() / currentHeight
        return widthDrift > MAX_AXIS_DRIFT || heightDrift > MAX_AXIS_DRIFT
    }
}
