package com.arcstream.studio.capture

/** Small pure geometry helpers for orienting camera pixels before they become immutable frames. */
data class CameraPixelSize(val width: Int, val height: Int)
data class CameraPixelPoint(val x: Int, val y: Int)

object CameraPixelTransform {
    fun outputSize(width: Int, height: Int, clockwiseDegrees: Int): CameraPixelSize =
        if (normalize(clockwiseDegrees) == 90 || normalize(clockwiseDegrees) == 270) {
            CameraPixelSize(height, width)
        } else {
            CameraPixelSize(width, height)
        }

    /** Coordinates after clockwise rotation, then optional horizontal mirror in the final orientation. */
    fun map(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        clockwiseDegrees: Int,
        mirrorHorizontally: Boolean
    ): CameraPixelPoint {
        val rotation = normalize(clockwiseDegrees)
        var outputX: Int
        var outputY: Int
        when (rotation) {
            90 -> { outputX = height - 1 - y; outputY = x }
            180 -> { outputX = width - 1 - x; outputY = height - 1 - y }
            270 -> { outputX = y; outputY = width - 1 - x }
            else -> { outputX = x; outputY = y }
        }
        if (mirrorHorizontally) {
            val outWidth = outputSize(width, height, rotation).width
            outputX = outWidth - 1 - outputX
        }
        return CameraPixelPoint(outputX, outputY)
    }

    private fun normalize(degrees: Int): Int = ((degrees % 360) + 360) % 360
}
