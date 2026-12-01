package com.arcstream.studio.capture

import com.arcstream.studio.ui.model.CameraFacing

/** Pixel transform applied at the Camera2 buffer boundary, before a frame enters the shared preview/program pipeline. */
data class CameraSourcePixelTransform(
    val clockwiseDegrees: Int,
    val mirrorHorizontally: Boolean
)

/**
 * Camera source orientation policy for a phone used as a webcam.
 *
 * Camera2's sensor orientation is mount metadata, the ImageReader dimensions are the actual buffer axes, the
 * scene aspect is the compositor's output frame, and display rotation is a device-UI concern. The source's
 * canonical orientation is deliberately landscape and does not change when the phone or scene rotates. Scene
 * portrait/landscape and output resolution are handled later by the shared layer Fit/Fill geometry.
 *
 * For a landscape buffer, sensor quadrants 0/90 use the landscape-up roll and 180/270 use the inverted roll;
 * this removes a device-dependent quarter-turn without discarding the sensor's 180-degree mounting direction.
 * A portrait buffer is turned onto the landscape source axis. Front-camera mirroring is applied once, after
 * orientation, in the final landscape coordinate system.
 */
object CameraSourcePresentation {
    fun transform(
        bufferWidth: Int,
        bufferHeight: Int,
        sensorOrientationDegrees: Int,
        facing: CameraFacing
    ): CameraSourcePixelTransform {
        val sensor = normalize(sensorOrientationDegrees)
        val landscapeRoll = if (sensor >= 180) 180 else 0
        val axisRotation = if (bufferWidth > 0 && bufferHeight > 0 && bufferWidth < bufferHeight) 90 else 0
        val rotation = (landscapeRoll + axisRotation) % 360
        return CameraSourcePixelTransform(
            clockwiseDegrees = rotation,
            mirrorHorizontally = facing == CameraFacing.FRONT
        )
    }

    private fun normalize(degrees: Int): Int = ((degrees % 360) + 360) % 360
}
