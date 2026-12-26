package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resolution-aware pixel crispness kernel shared by all GPU draw paths. */
class PixelClarityTest {
    @Test
    fun texelStepScalesWithOutputPixelsAndNeverDividesByZero() {
        assertEquals(0f, PixelClarity.texelStep(0), 0f)
        assertEquals(0f, PixelClarity.texelStep(-1), 0f)
        assertEquals(1.5f / 1280f, PixelClarity.texelStep(1280), 1e-6f)
        assertEquals(1.5f / 1920f, PixelClarity.texelStep(1920), 1e-6f)
        assertEquals(1.5f / 2560f, PixelClarity.texelStep(2560), 1e-6f)
        assertTrue(PixelClarity.texelStep(2560) < PixelClarity.texelStep(1280))
    }

    @Test
    fun flatAreasAreNotChangedByTheUnsharpKernel() {
        val flat = floatArrayOf(0.42f, 0.42f, 0.42f, 0.42f)
        assertEquals(0f, PixelClarity.lumaCorrection(0.42f, flat), 1e-6f)
    }

    @Test
    fun edgesAreSharpenedWithHaloClamp() {
        val darkNeighbors = floatArrayOf(0.2f, 0.2f, 0.2f, 0.2f)
        val brightEdge = PixelClarity.lumaCorrection(0.9f, darkNeighbors)
        assertTrue("bright edge must gain luma: $brightEdge", brightEdge > 0f)
        assertEquals(PixelClarity.LUMA_DELTA_CLAMP, brightEdge, 1e-6f)

        val brightNeighbors = floatArrayOf(0.9f, 0.9f, 0.9f, 0.9f)
        val darkEdge = PixelClarity.lumaCorrection(0.1f, brightNeighbors)
        assertTrue("dark edge must lose luma: $darkEdge", darkEdge < 0f)
        assertEquals(-PixelClarity.LUMA_DELTA_CLAMP, darkEdge, 1e-6f)
    }

    @Test
    fun subtleEdgesStayWithinClamp() {
        val neighbors = floatArrayOf(0.30f, 0.31f, 0.29f, 0.30f)
        val correction = PixelClarity.lumaCorrection(0.35f, neighbors)
        assertTrue(correction > 0f && correction < PixelClarity.LUMA_DELTA_CLAMP)
    }

    @Test
    fun sharpnessFloorNeverWeakensAnEnhancedGrade() {
        assertEquals(PixelClarity.UNSHARP_STRENGTH, PixelClarity.sharpnessFloor(0f), 0f)
        assertEquals(0.75f, PixelClarity.sharpnessFloor(0.75f), 0f)
    }
}
