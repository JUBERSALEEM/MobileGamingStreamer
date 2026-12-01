package com.arcstream.studio.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraPixelTransformTest {
    @Test
    fun `clockwise quarter turns swap dimensions and map corners`() {
        assertEquals(CameraPixelSize(3, 2), CameraPixelTransform.outputSize(2, 3, 90))
        assertEquals(CameraPixelPoint(2, 0), CameraPixelTransform.map(0, 0, 2, 3, 90, false))
        assertEquals(CameraPixelPoint(0, 1), CameraPixelTransform.map(1, 2, 2, 3, 90, false))
        assertEquals(CameraPixelPoint(0, 1), CameraPixelTransform.map(0, 0, 2, 3, 270, false))
    }

    @Test
    fun `front mirror is horizontal after orientation`() {
        assertEquals(CameraPixelPoint(1, 0), CameraPixelTransform.map(0, 0, 2, 3, 0, true))
        assertEquals(CameraPixelPoint(0, 0), CameraPixelTransform.map(0, 0, 2, 3, 90, true))
    }

    @Test
    fun `a portrait camera frame keeps its actual aspect after sensor orientation and front mirroring`() {
        val rearSize = CameraPixelTransform.outputSize(4, 3, 90)
        val frontSize = CameraPixelTransform.outputSize(4, 3, 90)

        assertEquals(CameraPixelSize(3, 4), rearSize)
        assertEquals("mirroring changes pixels, not frame dimensions", rearSize, frontSize)
        assertEquals(0.75f, rearSize.width.toFloat() / rearSize.height, 0.0001f)
        assertEquals(
            CameraPixelPoint(2, 0),
            CameraPixelTransform.map(0, 0, 4, 3, 90, false)
        )
        assertEquals(
            CameraPixelPoint(0, 0),
            CameraPixelTransform.map(0, 0, 4, 3, 90, true)
        )
    }

    @Test
    fun `half and full turns preserve dimensions`() {
        assertEquals(CameraPixelSize(2, 3), CameraPixelTransform.outputSize(2, 3, 180))
        assertEquals(CameraPixelPoint(1, 2), CameraPixelTransform.map(0, 0, 2, 3, 180, false))
        assertEquals(CameraPixelPoint(0, 0), CameraPixelTransform.map(0, 0, 2, 3, 0, false))
    }
}
