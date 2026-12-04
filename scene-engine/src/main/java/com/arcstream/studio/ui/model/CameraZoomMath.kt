package com.arcstream.studio.ui.model

/** Normalized center crop used only when hardware camera zoom is unavailable. */
data class NormalizedCameraCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

object CameraZoomMath {
    const val MIN_ZOOM = 1f
    const val MAX_SOFTWARE_ZOOM = 4f

    fun sanitize(zoom: Float, hardwareMaximum: Float): Float {
        val maximum = hardwareMaximum.takeIf { it.isFinite() && it >= MIN_ZOOM } ?: MAX_SOFTWARE_ZOOM
        return zoom.takeIf { it.isFinite() }?.coerceIn(MIN_ZOOM, maximum) ?: MIN_ZOOM
    }

    /** Centered source crop; layer geometry is deliberately not involved. */
    fun crop(zoom: Float): NormalizedCameraCrop {
        val safeZoom = sanitize(zoom, MAX_SOFTWARE_ZOOM)
        val span = 1f / safeZoom
        val inset = (1f - span) / 2f
        return NormalizedCameraCrop(inset, inset, inset + span, inset + span)
    }
}
