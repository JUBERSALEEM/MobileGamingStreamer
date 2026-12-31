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
    fun edgesAreSharpenedWithSmoothHaloSaturation() {
        val darkNeighbors = floatArrayOf(0.2f, 0.2f, 0.2f, 0.2f)
        // Raw delta = (0.9 - 0.2) * 0.45 = 0.315; smooth saturation gives
        // 0.315 / (1 + 0.315 / 0.06) ≈ 0.0504, never a hard ±0.06 flat top.
        val brightEdge = PixelClarity.lumaCorrection(0.9f, darkNeighbors)
        assertTrue("bright edge must gain luma: $brightEdge", brightEdge > 0f)
        assertTrue(brightEdge < PixelClarity.LUMA_DELTA_CLAMP)
        assertEquals(0.315f / (1f + 0.315f / PixelClarity.LUMA_DELTA_CLAMP), brightEdge, 1e-6f)

        val brightNeighbors = floatArrayOf(0.9f, 0.9f, 0.9f, 0.9f)
        val darkEdge = PixelClarity.lumaCorrection(0.1f, brightNeighbors)
        assertTrue("dark edge must lose luma: $darkEdge", darkEdge < 0f)
        assertTrue(darkEdge > -PixelClarity.LUMA_DELTA_CLAMP)
        assertEquals(-(0.36f / (1f + 0.36f / PixelClarity.LUMA_DELTA_CLAMP)), darkEdge, 1e-6f)
    }

    @Test
    fun subtleEdgesStayWithinClamp() {
        val neighbors = floatArrayOf(0.30f, 0.31f, 0.29f, 0.30f)
        val correction = PixelClarity.lumaCorrection(0.35f, neighbors)
        assertTrue(correction > 0f && correction < PixelClarity.LUMA_DELTA_CLAMP)
    }

    @Test
    fun texelStepAccountsForTheActualDrawnUvSpanOnPortraitCrops() {
        // A full-UV draw is unchanged.
        assertEquals(1.5f / 1440f, PixelClarity.texelStep(1440, 1f), 1e-6f)
        // Landscape 16:9 capture FILL-cropped into a 9:16 portrait canvas uses
        // only ~0.26 of the source U range: the output-pixel radius is 1.5 px,
        // not 1.5/1440 of the full texture.
        assertEquals(1.5f / 1440f * 0.26f, PixelClarity.texelStep(1440, 0.26f), 1e-6f)
        assertEquals(0f, PixelClarity.texelStep(0, 0.5f), 0f)
        assertEquals(0f, PixelClarity.texelStep(1440, -1f), 0f)
    }

    @Test
    fun sharpnessFloorNeverWeakensAnEnhancedGrade() {
        assertEquals(PixelClarity.UNSHARP_STRENGTH, PixelClarity.sharpnessFloor(0f), 0f)
        assertEquals(0.75f, PixelClarity.sharpnessFloor(0.75f), 0f)
    }
}
