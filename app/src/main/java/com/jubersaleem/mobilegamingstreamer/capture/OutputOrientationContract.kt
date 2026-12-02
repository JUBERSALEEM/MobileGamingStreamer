package com.jubersaleem.mobilegamingstreamer.capture

/** Pixel geometry, not screen/device orientation, defines each encoded output. */
object OutputOrientationContract {
    fun mismatch(expectedWidth: Int, expectedHeight: Int, actualWidth: Int, actualHeight: Int,
        rotation: Int = 0): String? {
        val rotated = ((rotation % 360) + 360) % 360
        // AVC over RTMP must have the correct pixels. Do not accept a swapped
        // canvas plus container/player rotation metadata: RTMP does not convey it.
        return if (actualWidth > 0 && actualHeight > 0 && rotated == 0 &&
            actualWidth == expectedWidth && actualHeight == expectedHeight) null
        else "Requested ${expectedWidth}x$expectedHeight, encoder reported ${actualWidth}x$actualHeight with rotation $rotation. Output orientation was not applied; stop and retry."
    }
}
