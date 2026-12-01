package com.arcstream.studio.capture

import com.arcstream.studio.ui.model.CameraFacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSourcePresentationTest {
    @Test
    fun `landscape camera buffers remain landscape independent of phone and scene orientation`() {
        listOf(0, 90, 180, 270).forEach { sensorOrientation ->
            listOf(CameraFacing.FRONT, CameraFacing.BACK).forEach { facing ->
                val transform = CameraSourcePresentation.transform(
                    bufferWidth = 640,
                    bufferHeight = 480,
                    sensorOrientationDegrees = sensorOrientation,
                    facing = facing
                )
                val result = CameraPixelTransform.outputSize(640, 480, transform.clockwiseDegrees)
                assertTrue("sensor $sensorOrientation / $facing", result.width >= result.height)
                assertEquals(facing == CameraFacing.FRONT, transform.mirrorHorizontally)
            }
        }
    }

    @Test
    fun `portrait camera buffers are normalized to the landscape webcam axis`() {
        listOf(0, 90, 180, 270).forEach { sensorOrientation ->
            val transform = CameraSourcePresentation.transform(
                bufferWidth = 480,
                bufferHeight = 640,
                sensorOrientationDegrees = sensorOrientation,
                facing = CameraFacing.BACK
            )
            val result = CameraPixelTransform.outputSize(480, 640, transform.clockwiseDegrees)
            assertTrue("sensor $sensorOrientation", result.width >= result.height)
            assertEquals(640, result.width)
            assertEquals(480, result.height)
        }
    }

    @Test
    fun `front mirroring is applied once after orientation and rear remains unmirrored`() {
        val front = CameraSourcePresentation.transform(640, 480, 270, CameraFacing.FRONT)
        val rear = CameraSourcePresentation.transform(640, 480, 90, CameraFacing.BACK)

        assertEquals(180, front.clockwiseDegrees)
        assertEquals(0, rear.clockwiseDegrees)
        assertTrue(front.mirrorHorizontally)
        assertFalse(rear.mirrorHorizontally)
    }

    @Test
    fun `invalid sensor angles normalize without rotating landscape buffers into portrait`() {
        val transform = CameraSourcePresentation.transform(640, 480, -90, CameraFacing.BACK)
        assertEquals(180, transform.clockwiseDegrees)
        assertTrue(CameraPixelTransform.outputSize(640, 480, transform.clockwiseDegrees).width >= 480)
    }
}
