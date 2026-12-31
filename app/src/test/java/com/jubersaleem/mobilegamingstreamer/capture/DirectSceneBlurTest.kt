package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 03B: the separable portrait background blur must apply the same
 * radius in output pixels on both passes. Pass 1 stretches one unit of source
 * UV across the cover quad's width in the blur FBO; pass 2 samples that FBO
 * at full output size.
 */
class DirectSceneBlurTest {

    @Test
    fun radiusFollowsTheOutputShortEdge() {
        assertEquals(54f, DirectSceneBlur.radiusPixels(0.05f, 1080, 1920), 0.001f)
        assertEquals(54f, DirectSceneBlur.radiusPixels(0.05f, 1920, 1080), 0.001f)
    }

    @Test
    fun bothPassesHaveEqualRadiusInOutputPixelsOnPortraitCanvas() {
        val width = 1080
        val height = 1920
        val coverWidth = height * 16f / 9f // landscape capture covering a portrait frame
        val radiusPx = DirectSceneBlur.radiusPixels(0.05f, width, height)
        val stepX = DirectSceneBlur.stepUv(radiusPx, coverWidth)
        val stepY = DirectSceneBlur.stepUv(radiusPx, height.toFloat())
        assertEquals(radiusPx / DirectSceneBlur.TAPS_PER_SIDE,
            stepX * coverWidth, 0.001f)
        assertEquals(radiusPx / DirectSceneBlur.TAPS_PER_SIDE,
            stepY * height, 0.001f)
        // The old formula divided stepX by the capture width (e.g. 1080),
        // over-blurring horizontally by coverWidth / captureWidth.
        assertTrue(coverWidth > 1080f)
    }

    @Test
    fun zeroRadiusOrDegenerateSpanNeverProducesNaN() {
        assertEquals(0f, DirectSceneBlur.stepUv(0f, 1920f), 0.001f)
        assertEquals(0f, DirectSceneBlur.stepUv(50f, 0f), 0.001f)
        assertEquals(0f, DirectSceneBlur.stepUv(50f, -1f), 0.001f)
    }
}
