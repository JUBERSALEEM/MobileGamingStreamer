package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Phase 03A: [OutputTransform] placements are top-left pixel rectangles,
 * while `glViewport` is bottom-left origin. These tests pin the conversion
 * used by [OutputGlProgram.draw] across asymmetric bands, FIT/FILL/CROP,
 * letterbox/pillarbox, multiple resolutions and orientation changes.
 */
class OutputViewportTest {

    private fun placement(
        sourceW: Int,
        sourceH: Int,
        outW: Int,
        outH: Int,
        scaling: ScalingMode = ScalingMode.FIT,
        rotation: Int = 0
    ): OutputTransform.Placement {
        val result = OutputTransform.resolve(
            sourceWidth = sourceW,
            sourceHeight = sourceH,
            outputWidth = outW,
            outputHeight = outH,
            scaling = scaling,
            rotationDegrees = rotation
        )
        check(result is OutputTransform.Result.Success) { "expected success, got $result" }
        return result.placement
    }

    private fun assertConverted(canvasW: Int, canvasH: Int, dest: OutputTransform.Rect) {
        val gl = OutputTransform.bottomLeftViewport(canvasW, canvasH, dest)
        assertEquals(dest.left, gl.left)
        assertEquals(dest.width, gl.width)
        assertEquals(dest.height, gl.height)
        assertEquals(canvasH - dest.top - dest.height, gl.top)
        // The top-left band above the destination must equal the GL band
        // below the viewport, both in pixels.
        assertEquals(dest.top, canvasH - (gl.top + gl.height))
    }

    @Test
    fun asymmetricTopAndBottomPlacementsAreFlippedNotPassedThrough() {
        val top = OutputTransform.Rect(0, 0, 1080, 400)
        val bottom = OutputTransform.Rect(0, 800, 1080, 400)
        assertEquals(OutputTransform.Rect(0, 800, 1080, 400),
            OutputTransform.bottomLeftViewport(1080, 1200, top))
        assertEquals(OutputTransform.Rect(0, 0, 1080, 400),
            OutputTransform.bottomLeftViewport(1080, 1200, bottom))
        assertNotEquals(top.top, OutputTransform.bottomLeftViewport(1080, 1200, top).top)
    }

    @Test
    fun fullCanvasAndSymmetricCentredPlacementsStayInvariant() {
        assertEquals(OutputTransform.Rect(0, 0, 1080, 1920),
            OutputTransform.bottomLeftViewport(1080, 1920, OutputTransform.Rect(0, 0, 1080, 1920)))
        // Centred 1920x1080 FIT into 1080x1920: top=656, height=608,
        // canvasH - top - height = 1920 - 656 - 608 = 656.
        val p = placement(1920, 1080, 1080, 1920, ScalingMode.FIT)
        assertEquals(656, p.destination.top)
        assertEquals(608, p.destination.height)
        assertConverted(1080, 1920, p.destination)
        assertEquals(p.destination, OutputTransform.bottomLeftViewport(1080, 1920, p.destination))
    }

    @Test
    fun oddLetterboxTotalIsNotShiftedByOnePixel() {
        // Square capture into a 1081-tall canvas: painted height 1080,
        // half-up rounding gives top=1, height=1080, leaving a 0-pixel
        // bottom band. Passing top=1 to glViewport would shift the frame
        // to top=0 (bottom=1) — a one-pixel vertical error.
        val p = placement(1080, 1080, 1080, 1081, ScalingMode.FIT)
        assertEquals(1, p.destination.top)
        assertEquals(1080, p.destination.height)
        val gl = OutputTransform.bottomLeftViewport(1080, 1081, p.destination)
        assertEquals(0, gl.top)
        assertEquals(1080, gl.height)
        assertConverted(1080, 1081, p.destination)
    }

    @Test
    fun fitLetterboxAndPillarboxConvertAtSeveralResolutions() {
        val cases = listOf(
            Triple(1440, 3120, Triple(2560, 1440, ScalingMode.FIT)),   // landscape letterbox? tall source → pillarbox
            Triple(1920, 1080, Triple(1080, 1920, ScalingMode.FIT)),   // portrait letterbox
            Triple(1080, 1920, Triple(720, 1280, ScalingMode.FIT)),    // portrait scaled FIT
            Triple(1920, 1080, Triple(1280, 720, ScalingMode.FIT)),    // landscape FIT
            Triple(1440, 3120, Triple(1080, 1920, ScalingMode.FIT))    // phone FIT
        )
        for ((sourceW, sourceH, out) in cases) {
            val (outW, outH, mode) = out
            val p = placement(sourceW, sourceH, outW, outH, mode)
            assertConverted(outW, outH, p.destination)
            when {
                p.destination.height < outH -> {
                    assertEquals("letterbox bands must account for the full height",
                        outH, p.destination.height + 2 * p.fill.height)
                    assertEquals(p.destination.top, p.fill.height)
                }
                p.destination.width < outW -> {
                    assertEquals("pillarbox bands must account for the full width",
                        outW, p.destination.width + 2 * p.fill.width)
                    assertEquals(p.destination.left, p.fill.width)
                }
                else -> assertEquals(OutputTransform.Rect.ZERO, p.fill)
            }
        }
    }

    @Test
    fun fillAndCropCoverTheWholeCanvasAtEveryOrientation() {
        for ((outW, outH) in listOf(2560 to 1440, 1080 to 1920, 720 to 1280, 1080 to 1081)) {
            for (mode in listOf(ScalingMode.FILL, ScalingMode.CROP)) {
                for ((srcW, srcH) in listOf(1920 to 1080, 1440 to 3120)) {
                    val p = placement(srcW, srcH, outW, outH, mode)
                    assertEquals(OutputTransform.Rect(0, 0, outW, outH), p.destination)
                    assertEquals(OutputTransform.Rect(0, 0, outW, outH),
                        OutputTransform.bottomLeftViewport(outW, outH, p.destination))
                }
            }
        }
    }

    @Test
    fun rotatedQuarterTurnPlacementsConvertCorrectly() {
        for (rotation in OutputTransform.SUPPORTED_ROTATIONS) {
            for (mode in ScalingMode.values()) {
                val p = placement(1920, 1080, 1080, 1920, mode, rotation)
                assertConverted(1080, 1920, p.destination)
            }
        }
    }

    @Test
    fun destinationProfileOrientationChangesConvertCorrectly() {
        for (orientation in OutputOrientation.values()) {
            for (quality in listOf("720p", "1080p", "1440p")) {
                val profile = DestinationProfile(orientation = orientation, quality = quality)
                val (outW, outH) = profile.dimensions()
                val p = OutputTransform.resolveFor(1440, 3120, profile) as OutputTransform.Result.Success
                assertConverted(outW, outH, p.placement.destination)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun outOfCanvasDestinationIsRejected() {
        OutputTransform.bottomLeftViewport(1080, 1920, OutputTransform.Rect(0, 1800, 1080, 200))
    }
}
