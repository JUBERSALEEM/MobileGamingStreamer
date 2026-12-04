package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraZoomMathTest {
    @Test
    fun `zoom changes the camera crop without changing source frame geometry`() {
        val crop = CameraZoomMath.crop(2f)
        assertEquals(0.25f, crop.left, 0.0001f)
        assertEquals(0.25f, crop.top, 0.0001f)
        assertEquals(0.75f, crop.right, 0.0001f)
        assertEquals(0.75f, crop.bottom, 0.0001f)
        assertEquals(NormalizedCameraCrop(0f, 0f, 1f, 1f), CameraZoomMath.crop(1f))
    }

    @Test
    fun `zoom is bounded and invalid values fall back to native`() {
        assertEquals(1f, CameraZoomMath.sanitize(Float.NaN, 8f))
        assertEquals(8f, CameraZoomMath.sanitize(99f, 8f))
        assertEquals(1f, CameraZoomMath.sanitize(0f, 8f))
    }
}
