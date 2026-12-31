package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 03B follow-up: full framing contract matrix against the REAL
 * [OutputTransform] and [CaptureTextureTransform] production code.
 *
 * Verifies source crop, destination, GL bottom-left viewport, UV crop mapping,
 * aspect-ratio preservation, rotation back-mapping and pan/tilt boundaries.
 * Geometry correctness is necessary but not sufficient for rendered visual
 * proof; device/receiver capture remains DEVICE PENDING.
 */
class OutputFramingMatrixTest {

    private val cases = listOf(
        1920 to 1080 to (1920 to 1080),
        1920 to 1080 to (1080 to 1920),
        1080 to 1920 to (1920 to 1080),
        1440 to 2560 to (1080 to 1920),
        2560 to 1440 to (1080 to 1920),
        1080 to 1920 to (1080 to 1920),
        1280 to 720 to (1280 to 720),
        1280 to 720 to (1080 to 1920),
        2560 to 1440 to (2560 to 1440),
        2560 to 1440 to (1080 to 1081),
        1080 to 1080 to (1080 to 1081),
        1080 to 1920 to (1079 to 1919)
    )

    private fun check(
        sw: Int, sh: Int, ow: Int, oh: Int,
        mode: ScalingMode, rotation: Int, pan: Int, tilt: Int
    ): OutputTransform.Placement {
        val result = OutputTransform.resolve(sw, sh, ow, oh, mode, rotation, pan, tilt)
        check(result is OutputTransform.Result.Success) { "unexpected rejection: $result" }
        val p = result.placement
        val crop = p.sourceCrop
        val dest = p.destination

        assertTrue("crop left ${crop.left}", crop.left >= 0)
        assertTrue("crop top ${crop.top}", crop.top >= 0)
        assertTrue("crop right ${crop.right} <= $sw", crop.right <= sw)
        assertTrue("crop bottom ${crop.bottom} <= $sh", crop.bottom <= sh)
        assertTrue("destination bounds", dest.left >= 0 && dest.top >= 0 &&
            dest.right <= ow && dest.bottom <= oh)

        val gl = OutputTransform.bottomLeftViewport(ow, oh, dest)
        assertEquals(dest.left, gl.left)
        assertEquals(dest.width, gl.width)
        assertEquals(dest.height, gl.height)
        assertEquals("top band must equal GL bottom band", dest.top, oh - (gl.top + gl.height))

        if (mode == ScalingMode.FIT) {
            assertTrue("FIT contained", dest.width <= ow && dest.height <= oh)
            val effectiveSw = if (rotation == 90 || rotation == 270) sh else sw
            val effectiveSh = if (rotation == 90 || rotation == 270) sw else sh
            assertTrue("FIT shows whole source", p.scale <= minOf(ow.toDouble() / effectiveSw, oh.toDouble() / effectiveSh) + 1e-9)
            if (dest.height < oh) assertEquals(dest.top, p.fill.height)
            else if (dest.width < ow) assertEquals(dest.left, p.fill.width)
            else assertEquals(OutputTransform.Rect.ZERO, p.fill)
        } else {
            assertEquals("FILL/CROP must cover canvas", OutputTransform.Rect(0, 0, ow, oh), dest)
            assertEquals(OutputTransform.Rect.ZERO, p.fill)
        }

        // Real UV mapping used by DualOutputEngine.drawPipeline + OutputGlProgram.draw.
        val u0 = (crop.left / sw.toFloat()).coerceIn(0f, 1f)
        val u1 = (crop.right / sw.toFloat()).coerceIn(0f, 1f)
        val v0 = (1f - crop.bottom / sh.toFloat()).coerceIn(0f, 1f)
        val v1 = (1f - crop.top / sh.toFloat()).coerceIn(0f, 1f)
        assertTrue("UV order", u0 <= u1 && v0 <= v1)
        val st = FloatArray(16)
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        CaptureTextureTransform.compose(st, identity, u0, v0, u1 - u0, v1 - v0)
        // Column-major: s=0,t=0 -> (st[12], st[13]); s=1,t=1 -> (st[12]+st[0]+st[4], st[13]+st[1]+st[5]).
        assertEquals(crop.left.toFloat(), st[12] * sw, 0.01f)
        assertEquals(crop.bottom.toFloat(), (1f - st[13]) * sh, 0.01f)
        assertEquals(crop.right.toFloat(), (st[12] + st[0] + st[4]) * sw, 0.01f)
        assertEquals(crop.top.toFloat(), (1f - (st[13] + st[1] + st[5])) * sh, 0.01f)
        return p
    }

    @Test
    fun requiredResolutionMatrixAllScalingModes() {
        for ((src, out) in cases) {
            val (sw, sh) = src
            val (ow, oh) = out
            for (mode in ScalingMode.values()) check(sw, sh, ow, oh, mode, 0, 0, 0)
        }
    }

    @Test
    fun allFourRotationsAndPanTiltBoundaries() {
        for ((src, out) in cases.take(9)) {
            val (sw, sh) = src
            val (ow, oh) = out
            for (rotation in OutputTransform.SUPPORTED_ROTATIONS) {
                for (mode in ScalingMode.values()) {
                    for ((pan, tilt) in listOf(-100 to -100, 0 to 0, 100 to 100, 100 to -100)) {
                        check(sw, sh, ow, oh, mode, rotation, pan, tilt)
                    }
                }
            }
        }
    }

    @Test
    fun oddLetterboxViewportConversionIsExact() {
        val p = check(1080, 1080, 1080, 1081, ScalingMode.FIT, 0, 0, 0)
        assertEquals(OutputTransform.Rect(0, 1, 1080, 1080), p.destination)
        assertEquals(0, OutputTransform.bottomLeftViewport(1080, 1081, p.destination).top)
        val portrait = check(1920, 1080, 1080, 1920, ScalingMode.FIT, 0, 0, 0)
        assertEquals(656, portrait.destination.top)
        assertEquals(608, portrait.destination.height)
        assertEquals(656, OutputTransform.bottomLeftViewport(1080, 1920, portrait.destination).top)
    }

    @Test
    fun simultaneousDestinationsKeepIndependentGeometry() {
        val first = check(1920, 1080, 1920, 1080, ScalingMode.FILL, 0, 0, 0)
        check(1920, 1080, 1080, 1920, ScalingMode.FIT, 0, 0, 0)
        check(1920, 1080, 2560, 1440, ScalingMode.CROP, 0, 100, -100)
        assertEquals(OutputTransform.Rect(0, 0, 1920, 1080), first.destination)
        assertFalse(first.letterboxed)
    }
}
