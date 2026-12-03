package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class DirectSceneGeometryTest {
    @Test fun sceneCoordinatesStayUprightInBothOrientationsAndAt1440p() {
        for ((w, h) in listOf(2560 to 1440, 1440 to 2560, 640 to 360, 360 to 640)) {
            assertArrayEquals(floatArrayOf(-1f, 1f, 1f, 1f, -1f, -1f, 1f, -1f),
                DirectSceneGeometry.vertices(0f, 0f, w.toFloat(), h.toFloat(), w, h, 0f, 0f, 0f), 0.00001f)
        }
    }
    @Test fun sourceRotatesClockwiseAroundItsOwnCentre() {
        val vertices = DirectSceneGeometry.vertices(25f, 25f, 75f, 75f, 100, 100, 90f, 50f, 50f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f, -0.5f), vertices, 0.00001f)
    }
    @Test fun reusableScratchIsIdenticalAcrossRotationsAndOrientations() {
        val scratch = FloatArray(8)
        for ((w, h) in listOf(2560 to 1440, 1440 to 2560)) for (rotation in listOf(0f, 45f, 90f, 270f)) {
            val expected = DirectSceneGeometry.vertices(20f, 40f, 500f, 800f, w, h, rotation, 260f, 420f)
            assertTrue(scratch === DirectSceneGeometry.writeVertices(scratch, 20f, 40f, 500f, 800f, w, h, rotation, 260f, 420f))
            assertArrayEquals(expected, scratch, 0.00001f)
        }
    }
    @Test fun scissorUsesOriginalAxisAlignedBoxAndClampsOffscreenLayers() {
        assertEquals(DirectSceneGeometry.Clip(0, 30, 80, 70), DirectSceneGeometry.clip(-20f, -10f, 80f, 70f, 100, 100))
        assertEquals(DirectSceneGeometry.Clip(100, 0, 0, 0), DirectSceneGeometry.clip(120f, 120f, 150f, 150f, 100, 100))
        assertEquals(DirectSceneGeometry.Clip(10, 69, 21, 21), DirectSceneGeometry.clip(10.2f, 10.2f, 30.2f, 30.2f, 100, 100))
    }
}
