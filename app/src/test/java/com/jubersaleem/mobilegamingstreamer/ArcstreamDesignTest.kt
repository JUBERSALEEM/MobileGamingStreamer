package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import com.jubersaleem.mobilegamingstreamer.studio.canvas.arcstreamPreviewMeasure
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class ArcstreamDesignTest {
    private fun luminance(c: Color): Double {
        fun linear(v: Float): Double = if (v <= .04045f) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
        return .2126 * linear(c.red) + .7152 * linear(c.green) + .0722 * linear(c.blue)
    }
    @Test fun textHasReadableContrastOnAllSurfaces() {
        for (bg in ArcstreamDesign.background + ArcstreamDesign.card + ArcstreamDesign.pill) {
            for (fg in listOf(ArcstreamDesign.text, ArcstreamDesign.navy)) {
                val a = luminance(bg); val b = luminance(fg)
                assertTrue("Normal text contrast must be at least 4.5:1", (maxOf(a,b)+.05)/(minOf(a,b)+.05) >= 4.5)
            }
        }
    }
    // The supplied muted token is only ~3.94:1 on the darkest reference background.
    // Pin it separately without falsely claiming WCAG AA for normal-sized muted copy.
    @Test fun referenceMutedContrastDoesNotRegress() {
        val a = luminance(ArcstreamDesign.background.last())
        val b = luminance(ArcstreamDesign.muted)
        assertTrue((a + .05) / (b + .05) >= 3.9)
    }
    @Test fun referenceColorsAreExact() {
        assertEquals(Color(0xFFF2F8FE), ArcstreamDesign.background[0])
        assertEquals(Color(0xFFE6EFF9), ArcstreamDesign.background[1])
        assertEquals(Color(0xFFDCE8F6), ArcstreamDesign.background[2])
        assertEquals(Color(0xFF0F253D), ArcstreamDesign.text)
    }
    @Test fun previewFitsLandscapeBounds() {
        val result = arcstreamPreviewMeasure(400f, 400f, 16f/9f)
        assertEquals(400f, result.width, .01f)
        assertEquals(225f, result.height, .01f)
    }
    @Test fun previewFitsPortraitBounds() {
        val result = arcstreamPreviewMeasure(400f, 400f, 9f/16f)
        assertEquals(225f, result.width, .01f)
        assertEquals(400f, result.height, .01f)
    }
    @Test(expected = IllegalArgumentException::class) fun previewRejectsNan() {
        arcstreamPreviewMeasure(Float.NaN, 400f, 1f)
    }
    @Test(expected = IllegalArgumentException::class) fun previewRejectsZeroRatio() {
        arcstreamPreviewMeasure(400f, 400f, 0f)
    }
}
