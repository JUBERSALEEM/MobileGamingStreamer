package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 1: the transformation maths must be *provable*, not plausible.
 *
 * Every assertion here is an exact pixel expectation that a reviewer can
 * reproduce with a calculator from the documented formula
 * (`scale = min|max(out/src)`, `result = round(x)`). Nothing asserts
 * "something non-null came back".
 */
class OutputTransformTest {

    private fun placement(
        sourceW: Int,
        sourceH: Int,
        outW: Int,
        outH: Int,
        scaling: ScalingMode = ScalingMode.FIT,
        rotation: Int = 0,
        pan: Int = 0,
        tilt: Int = 0
    ): OutputTransform.Placement {
        val result = OutputTransform.resolve(
            sourceWidth = sourceW,
            sourceHeight = sourceH,
            outputWidth = outW,
            outputHeight = outH,
            scaling = scaling,
            rotationDegrees = rotation,
            cropPanPercent = pan,
            cropTiltPercent = tilt
        )
        assertTrue("expected success, got $result", result is OutputTransform.Result.Success)
        return (result as OutputTransform.Result.Success).placement
    }

    private fun rejection(
        sourceW: Int,
        sourceH: Int,
        outW: Int,
        outH: Int,
        rotation: Int = 0,
        pan: Int = 0,
        tilt: Int = 0
    ): OutputTransform.Rejection {
        val result = OutputTransform.resolve(
            sourceWidth = sourceW,
            sourceHeight = sourceH,
            outputWidth = outW,
            outputHeight = outH,
            scaling = ScalingMode.FIT,
            rotationDegrees = rotation,
            cropPanPercent = pan,
            cropTiltPercent = tilt
        )
        assertTrue("expected failure, got $result", result is OutputTransform.Result.Failure)
        return (result as OutputTransform.Result.Failure).rejection
    }

    // ---- 1. the two real targets ------------------------------------

    @Test
    fun landscape1440pFromAPhoneShapedFrameFitsWithoutDistortion() {
        // S25 Ultra-ish capture 1440×3120 → 2560×1440 canvas.
        // contain = min(2560/1440, 1440/3120) = min(1.7778, 0.4615) = 0.4615
        val p = placement(1440, 3120, 2560, 1440, ScalingMode.FIT)
        // Painted 1440*0.4615 = 664.6 wide, centred at x=947.69.
        // Edges round half-up: left 948, right round(947.69+664.6)=1612,
        // so width = 1612-948 = 664 (edge-consistent, not independently
        // rounded, which would leave a seam).
        assertEquals(948, p.destination.left)
        assertEquals(664, p.destination.width)
        assertEquals(1440, p.destination.height)
        assertEquals(1612, p.destination.right)
        // Bars on left/right: the reported band is ONE side's inset.
        assertTrue(p.letterboxed)
        assertEquals(948, p.fill.width)
        assertEquals(1440, p.fill.height)
        // Aspect ratio preserved to within a pixel.
        assertAspectPreserved(p.destination, 1440.0 / 3120.0)
    }

    @Test
    fun portrait1080x1920IsAGenuinePortraitCanvas() {
        val p = placement(1440, 3120, 1080, 1920, ScalingMode.FIT)
        assertEquals(1080, p.outputWidth)
        assertEquals(1920, p.outputHeight)
        // contain = min(1080/1440, 1920/3120) = min(0.75, 0.6154) = 0.6154
        assertEquals(886, p.destination.width)
        assertEquals(1920, p.destination.height)
        assertEquals((1080 - 886) / 2, p.destination.left)
        assertAspectPreserved(p.destination, 1440.0 / 3120.0)
        // Portrait is real: the canvas is taller than it is wide and the
        // destination is inside it, not transposed after the fact.
        assertTrue(p.outputHeight > p.outputWidth)
        assertTrue(p.destination.bottom <= p.outputHeight)
        assertTrue(p.destination.right <= p.outputWidth)
    }

    // ---- 2. orientation crossing ------------------------------------

    @Test
    fun landscapeSourceIntoPortraitOutputLetterboxesTopAndBottomNeverStretches() {
        // 1920×1080 source → 1080×1920 canvas.
        // contain = min(1080/1920, 1920/1080) = min(0.5625, 1.7778) = 0.5625
        val p = placement(1920, 1080, 1080, 1920, ScalingMode.FIT)
        assertEquals(1080, p.destination.width)  // full width
        assertEquals(608, p.destination.height)  // 1080 * 0.5625 = 607.5 → 608
        assertEquals(0, p.destination.left)
        assertEquals((1920 - 608) / 2, p.destination.top)
        assertAspectPreserved(p.destination, 1920.0 / 1080.0)
        // The bar is a horizontal band, not a stretch.
        assertEquals(656, p.fill.height)
        assertEquals(1080, p.fill.width)
    }

    @Test
    fun portraitSourceIntoLandscapeOutputPillarboxes() {
        // 1080×1920 source → 1920×1080 canvas.
        // contain = min(1920/1080, 1080/1920) = min(1.7778, 0.5625) = 0.5625
        val p = placement(1080, 1920, 1920, 1080, ScalingMode.FIT)
        assertEquals(608, p.destination.width)
        assertEquals(1080, p.destination.height)
        assertEquals((1920 - 608) / 2, p.destination.left)
        assertEquals(0, p.destination.top)
        assertAspectPreserved(p.destination, 1080.0 / 1920.0)
        assertEquals(656, p.fill.width)
        assertEquals(1080, p.fill.height)
    }

    // ---- 3. identical aspect ratios --------------------------------

    @Test
    fun sameAspectRatioFillsExactlyWithNoBars() {
        val p = placement(1920, 1080, 2560, 1440, ScalingMode.FIT)
        assertEquals(OutputTransform.Rect(0, 0, 2560, 1440), p.destination)
        assertFalse(p.letterboxed)
        assertEquals(OutputTransform.Rect.ZERO, p.fill)
        assertEquals(2560.0 / 1920.0, p.scale, 1e-9)
        // Whole source used: no crop.
        assertEquals(1920, p.sourceCrop.width)
        assertEquals(1080, p.sourceCrop.height)
    }

    @Test
    fun squareSourceContentIsHandledBothWays() {
        val wide = placement(1000, 1000, 1920, 1080, ScalingMode.FIT)
        assertEquals(1080, wide.destination.width)
        assertEquals(1080, wide.destination.height)
        assertEquals((1920 - 1080) / 2, wide.destination.left)

        val tall = placement(1000, 1000, 1080, 1920, ScalingMode.FIT)
        assertEquals(1080, tall.destination.width)
        assertEquals(1080, tall.destination.height)
        assertEquals((1920 - 1080) / 2, tall.destination.top)
        assertAspectPreserved(wide.destination, 1.0)
        assertAspectPreserved(tall.destination, 1.0)
    }

    // ---- 4. wider and taller aspect ratios -------------------------

    @Test
    fun ultrawideSourceIsLetterboxedNotCroppedInFit() {
        // 3440×1440 (2.389) into 2560×1440 (1.778).
        // contain = min(2560/3440, 1440/1440) = 0.7442
        val p = placement(3440, 1440, 2560, 1440, ScalingMode.FIT)
        assertEquals(2560, p.destination.width)
        assertEquals(1072, p.destination.height) // 1440*0.7442 = 1071.6 → 1072
        assertTrue(p.letterboxed)
        assertEquals(184, p.fill.height)
        assertAspectPreserved(p.destination, 3440.0 / 1440.0)
    }

    @Test
    fun veryTallSourceIsPillarboxedInFit() {
        // 1080×2400 into 1080×1920.
        // contain = min(1080/1080, 1920/2400) = 0.8
        val p = placement(1080, 2400, 1080, 1920, ScalingMode.FIT)
        assertEquals(864, p.destination.width) // 1080*0.8
        assertEquals(1920, p.destination.height)
        assertEquals((1080 - 864) / 2, p.destination.left)
        assertAspectPreserved(p.destination, 1080.0 / 2400.0)
    }

    // ---- 5. centre crop, fill and crop semantics -------------------

    @Test
    fun fillCoversTheCanvasAndCropsTheOverflow() {
        // 1920×1080 → 1080×1920 with FILL.
        // cover = max(1080/1920, 1920/1080) = 1.7778
        val p = placement(1920, 1080, 1080, 1920, ScalingMode.FILL)
        assertEquals(OutputTransform.Rect(0, 0, 1080, 1920), p.destination)
        assertFalse(p.letterboxed)
        // Source used: 1080/1.7778 = 607.5 wide of the 1920 available
        // (edges round half-up, so a 608th column is included).
        assertEquals(608, p.sourceCrop.width)
        assertEquals(1080, p.sourceCrop.height)
        // Centred crop: 1920-608 = 1312 spare, split evenly.
        assertEquals(656, p.sourceCrop.left)
        assertEquals(0, p.sourceCrop.top)
        assertEquals(1.7778, p.scale, 1e-3)
    }

    @Test
    fun cropModeIsCentredAtZeroPanAndTilt() {
        val centred = placement(1920, 1080, 1080, 1920, ScalingMode.CROP, pan = 0, tilt = 0)
        val filled = placement(1920, 1080, 1080, 1920, ScalingMode.FILL)
        assertEquals(filled.sourceCrop, centred.sourceCrop)
        assertEquals(filled.destination, centred.destination)
    }

    // ---- 6. pan and tilt -------------------------------------------

    @Test
    fun panMovesTheCropWindowAndStopsAtTheFrameEdge() {
        // 1920×1080 → 1080×1920 CROP. Spare width = 1920-608 = 1312.
        val left = placement(1920, 1080, 1080, 1920, ScalingMode.CROP, pan = -100)
        val centre = placement(1920, 1080, 1080, 1920, ScalingMode.CROP, pan = 0)
        val right = placement(1920, 1080, 1080, 1920, ScalingMode.CROP, pan = 100)

        // -100 shows the LEFT edge, +100 the RIGHT edge.
        assertEquals(0, left.sourceCrop.left)
        assertEquals(656, centre.sourceCrop.left)
        // The spare width is 1920-607.5 = 1312.5 source pixels, so the
        // extreme lands on column 1312.5 and rounds to 1313.
        assertEquals(1313, right.sourceCrop.left)

        // The invariants that actually matter: the window never runs
        // past the frame edge, and panning never rescales.
        assertEquals(1920, right.sourceCrop.right)
        assertEquals(0, left.sourceCrop.left)
        for (p in listOf(left, centre, right)) {
            assertTrue("crop inside frame: ${p.sourceCrop}", p.sourceCrop.left >= 0)
            assertTrue("crop inside frame: ${p.sourceCrop}", p.sourceCrop.right <= 1920)
            // The visible width is 1080/1.7778 = 607.5 source pixels, so
            // the integer window is 607 or 608 depending on where it
            // lands. Panning must never change it by more than that.
            assertTrue(
                "window width should stay ~607-608, was ${p.sourceCrop.width}",
                p.sourceCrop.width in 607..608
            )
        }
    }

    @Test
    fun tiltMovesTheCropWindowVerticallyAndStopsAtTheFrameEdge() {
        // 1080×1920 → 1920×1080 CROP. Spare height = 1920-608 = 1312.
        val top = placement(1080, 1920, 1920, 1080, ScalingMode.CROP, tilt = -100)
        val middle = placement(1080, 1920, 1920, 1080, ScalingMode.CROP, tilt = 0)
        val bottom = placement(1080, 1920, 1920, 1080, ScalingMode.CROP, tilt = 100)
        assertEquals(0, top.sourceCrop.top)
        assertEquals(656, middle.sourceCrop.top)
        // Same half-pixel behaviour on the vertical axis.
        assertEquals(1313, bottom.sourceCrop.top)
        // Never past the bottom edge, and never rescaled by tilting.
        assertEquals(1920, bottom.sourceCrop.bottom)
        assertEquals(0, top.sourceCrop.top)
        for (p in listOf(top, middle, bottom)) {
            assertTrue("crop inside frame: ${p.sourceCrop}", p.sourceCrop.top >= 0)
            assertTrue("crop inside frame: ${p.sourceCrop}", p.sourceCrop.bottom <= 1920)
            assertTrue(
                "visible height should stay ~607-608, was ${p.sourceCrop.height}",
                p.sourceCrop.height in 607..608
            )
        }
    }

    @Test
    fun panIsIgnoredWhenThereIsNoHorizontalOverflow() {
        // 3440×1440 → 2560×1440 FILL: overflow is horizontal only,
        // vertical pan must be a no-op rather than inventing movement.
        val p0 = placement(3440, 1440, 2560, 1440, ScalingMode.CROP, tilt = 0)
        val p1 = placement(3440, 1440, 2560, 1440, ScalingMode.CROP, tilt = 100)
        assertEquals(p0.sourceCrop, p1.sourceCrop)
        // ...and the horizontal overflow does move.
        val left = placement(3440, 1440, 2560, 1440, ScalingMode.CROP, pan = -100)
        val right = placement(3440, 1440, 2560, 1440, ScalingMode.CROP, pan = 100)
        assertNotEquals(left.sourceCrop.left, right.sourceCrop.left)
        assertEquals(0, left.sourceCrop.left)
        assertEquals(3440 - 2560, right.sourceCrop.left)
    }

    // ---- 7. rotation of source content -----------------------------

    @Test
    fun quarterTurnTransposesTheFitAndKeepsTheCanvasOrientation() {
        // A physically sideways capture 1920×1080 rotated 90° behaves
        // like a 1080×1920 source: in a portrait canvas it now fits by
        // height with side bars, exactly as the unrotated tall case does.
        val p = placement(1920, 1080, 1080, 1920, ScalingMode.FIT, rotation = 90)
        assertEquals(1080, p.outputWidth)
        assertEquals(1920, p.outputHeight)
        assertEquals(90, p.rotationDegrees)
        // Rotated source is 1080×1920 → contain = min(1080/1080,1920/1920)=1.0
        assertEquals(1080, p.destination.width)
        assertEquals(1920, p.destination.height)
        assertEquals(1.0, p.scale, 1e-9)
        assertFalse(p.letterboxed)
    }

    @Test
    fun oneEightyTurnIsASourceFlipWithIdenticalGeometry() {
        val straight = placement(1920, 1080, 2560, 1440, ScalingMode.FIT)
        val flipped = placement(1920, 1080, 2560, 1440, ScalingMode.FIT, rotation = 180)
        assertEquals(straight.destination, flipped.destination)
        assertEquals(straight.sourceCrop, flipped.sourceCrop)
        assertEquals(straight.scale, flipped.scale, 1e-9)
        assertEquals(180, flipped.rotationDegrees)
    }

    @Test
    fun everySupportedRotationProducesACropInsideTheSourceFrame() {
        for (rotation in OutputTransform.SUPPORTED_ROTATIONS) {
            for (mode in ScalingMode.values()) {
                val p = placement(1440, 3120, 1080, 1920, mode, rotation = rotation)
                assertTrue(
                    "rotation $rotation $mode crop must be inside the frame: ${p.sourceCrop}",
                    p.sourceCrop.left >= 0 && p.sourceCrop.top >= 0 &&
                        p.sourceCrop.right <= 1440 && p.sourceCrop.bottom <= 3120 &&
                        !p.sourceCrop.isEmpty
                )
            }
        }
    }

    // ---- 8. boundaries and invalid input ---------------------------

    @Test
    fun invalidSourceAndOutputDimensionsAreNamedRejections() {
        assertTrue(rejection(0, 1080, 1920, 1080) is OutputTransform.Rejection.InvalidSource)
        assertTrue(rejection(-5, 1080, 1920, 1080) is OutputTransform.Rejection.InvalidSource)
        assertTrue(rejection(1920, 0, 1920, 1080) is OutputTransform.Rejection.InvalidSource)
        assertTrue(rejection(1920, 1080, 0, 1080) is OutputTransform.Rejection.InvalidOutput)
        assertTrue(rejection(1920, 1080, 1920, -1) is OutputTransform.Rejection.InvalidOutput)
    }

    @Test
    fun oversizedCanvasIsRefusedRatherThanOverflowing() {
        val tooBig = OutputTransform.MAX_DIMENSION + 1
        val rej = rejection(1920, 1080, tooBig, 1080)
        assertTrue(rej is OutputTransform.Rejection.DimensionTooLarge)
        assertTrue((rej as OutputTransform.Rejection.DimensionTooLarge).message().contains("maximum"))
    }

    @Test
    fun unsupportedRotationAndOutOfRangePanAreRefused() {
        assertTrue(rejection(1920, 1080, 1920, 1080, rotation = 45)
            is OutputTransform.Rejection.UnsupportedRotation)
        assertTrue(rejection(1920, 1080, 1920, 1080, pan = 101)
            is OutputTransform.Rejection.PanOutOfRange)
        assertTrue(rejection(1920, 1080, 1920, 1080, tilt = -101)
            is OutputTransform.Rejection.PanOutOfRange)
    }

    @Test
    fun onePixelSourcesAndCanvasesStayConsistent() {
        val p = placement(1, 1, 1, 1, ScalingMode.FIT)
        assertEquals(OutputTransform.Rect(0, 0, 1, 1), p.destination)
        assertFalse(p.letterboxed)
        val thin = placement(1, 4000, 1920, 1080, ScalingMode.FILL)
        assertTrue(thin.sourceCrop.width >= 1)
        assertTrue(thin.sourceCrop.height >= 1)
    }

    @Test
    fun extremeAspectExtremesNeverProduceANegativeOrEmptyRect() {
        val cases = listOf(
            Triple(1, 8192, 1920 to 1080),
            Triple(8192, 1, 1080 to 1920),
            Triple(3, 5, 2560 to 1440),
            Triple(4000, 4001, 720 to 720)
        )
        for ((w, h, out) in cases) {
            for (mode in ScalingMode.values()) {
                val p = placement(w, h, out.first, out.second, mode)
                // The crop is always a real, in-bounds region.
                assertTrue("crop non-empty for $w×$h $mode", !p.sourceCrop.isEmpty)
                assertTrue("crop left in bounds $w×$h $mode", p.sourceCrop.left >= 0)
                assertTrue("crop top in bounds $w×$h $mode", p.sourceCrop.top >= 0)
                assertTrue("crop in bounds $w×$h $mode", p.sourceCrop.right <= w)
                assertTrue("crop in bounds $w×$h $mode", p.sourceCrop.bottom <= h)
                // The destination is never negative or out of the canvas.
                assertTrue("dest non-negative $w×$h $mode", p.destination.left >= 0)
                assertTrue("dest non-negative $w×$h $mode", p.destination.top >= 0)
                assertTrue("dest inside canvas $w×$h $mode", p.destination.right <= out.first)
                assertTrue("dest inside canvas $w×$h $mode", p.destination.bottom <= out.second)
                // Aspect extremes are allowed to round to zero on a
                // degenerate axis under FIT (a 1x8192 source in a 16:9
                // canvas is genuinely sub-pixel wide). FILL/CROP scale to
                // cover, so they must always produce a drawable rect.
                if (mode != ScalingMode.FIT) {
                    assertTrue("covering mode must fill: $w×$h $mode", !p.destination.isEmpty)
                }
            }
        }
    }

    // ---- 9. numerical stability ------------------------------------

    @Test
    fun destinationNeverOverflowsTheCanvasForAnyRealisticInput() {
        val sources = listOf(1440 to 3120, 1080 to 2400, 1920 to 1080, 2560 to 1440, 3840 to 2160)
        val outputs = listOf(1280 to 720, 1920 to 1080, 2560 to 1440, 1080 to 1920, 720 to 1280)
        for ((sw, sh) in sources) {
            for ((ow, oh) in outputs) {
                for (mode in ScalingMode.values()) {
                    for (pan in listOf(-100, -33, 0, 33, 100)) {
                        for (tilt in listOf(-100, 0, 100)) {
                            val p = placement(sw, sh, ow, oh, mode, pan = pan, tilt = tilt)
                            assertTrue(
                                "overflow $sw×$sh→$ow×$oh $mode pan=$pan tilt=$tilt: ${p.destination}",
                                p.destination.right <= ow && p.destination.bottom <= oh &&
                                    p.destination.left >= 0 && p.destination.top >= 0
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun fitIsAlwaysContainedAndFillAlwaysCoversForEveryAspectPair() {
        val sizes = listOf(
            1 to 1, 16 to 9, 9 to 16, 4 to 3, 3 to 4, 21 to 9, 2 to 1, 1 to 2, 3440 to 1440
        )
        for ((sw, sh) in sizes) {
            for ((ow, oh) in sizes) {
                val fit = placement(sw, sh, ow, oh, ScalingMode.FIT)
                // Contained: never paints outside the canvas on BOTH axes
                // (one axis is exact by construction, the other is inside).
                assertTrue(fit.destination.right <= ow && fit.destination.bottom <= oh)
                val fill = placement(sw, sh, ow, oh, ScalingMode.FILL)
                // Covered: the destination is the whole canvas.
                assertEquals(OutputTransform.Rect(0, 0, ow, oh), fill.destination)
                assertFalse(fill.letterboxed)
            }
        }
    }

    @Test
    fun scaleIsMonotonicAcrossCanvasSize() {
        // A bigger canvas must never use a smaller scale for the same
        // source: this catches inverted min/max that tests otherwise miss.
        val small = placement(1920, 1080, 1280, 720, ScalingMode.FIT)
        val large = placement(1920, 1080, 2560, 1440, ScalingMode.FIT)
        assertTrue(large.scale > small.scale)
        val smallFill = placement(1920, 1080, 1280, 720, ScalingMode.FILL)
        val largeFill = placement(1920, 1080, 2560, 1440, ScalingMode.FILL)
        assertTrue(largeFill.scale > smallFill.scale)
    }

    @Test
    fun fitNeverUsesMoreScaleThanFillForTheSamePair() {
        // FIT is the contained scale, FILL the covering one: FIT <= FILL
        // for every source/canvas pair. Comparing FIT against FILL is
        // meaningful; comparing different modes for the same pair was
        // the mistake the earlier version of this test made.
        val sizes = listOf(1440 to 3120, 1920 to 1080, 1080 to 1920, 3440 to 1440, 1000 to 1000)
        val outputs = listOf(2560 to 1440, 1080 to 1920, 1280 to 720)
        for ((sw, sh) in sizes) {
            for ((ow, oh) in outputs) {
                val fit = placement(sw, sh, ow, oh, ScalingMode.FIT)
                val fill = placement(sw, sh, ow, oh, ScalingMode.FILL)
                assertTrue(
                    "FIT scale must not exceed FILL for $sw×$sh→$ow×$oh",
                    fit.scale <= fill.scale + 1e-9
                )
            }
        }
    }

    @Test
    fun profileDrivenResolutionMatchesTheDocumentedDimensions() {
        val landscape = DestinationProfile(
            orientation = OutputOrientation.LANDSCAPE,
            quality = "1440p",
            fps = 60
        )
        val portrait = DestinationProfile(
            orientation = OutputOrientation.PORTRAIT,
            quality = "1080p",
            fps = 60,
            scaling = ScalingMode.FILL
        )
        assertEquals(2560 to 1440, landscape.dimensions())
        assertEquals(1080 to 1920, portrait.dimensions())

        val a = OutputTransform.resolveFor(1440, 3120, landscape)
        val b = OutputTransform.resolveFor(1440, 3120, portrait)
        val pa = (a as OutputTransform.Result.Success).placement
        val pb = (b as OutputTransform.Result.Success).placement
        // Two destinations, two genuinely different canvases.
        assertEquals(2560, pa.outputWidth)
        assertEquals(1440, pa.outputHeight)
        assertEquals(1080, pb.outputWidth)
        assertEquals(1920, pb.outputHeight)
        assertNotEquals(pa.destination, pb.destination)
        // The portrait one is FILL, so it must cover its canvas.
        assertFalse(pb.letterboxed)
        assertEquals(OutputTransform.Rect(0, 0, 1080, 1920), pb.destination)
    }

    private fun assertAspectPreserved(rect: OutputTransform.Rect, expected: Double) {
        val actual = rect.width.toDouble() / rect.height.toDouble()
        assertEquals(
            "aspect ${rect.width}:${rect.height} should be ~$expected",
            expected,
            actual,
            0.01
        )
    }
}
