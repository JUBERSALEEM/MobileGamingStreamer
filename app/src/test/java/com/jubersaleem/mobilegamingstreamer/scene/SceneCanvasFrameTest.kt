package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R5 frame actions: FIT/FILL/FULL/RESET math, ceiling, codec, funnel. */
class SceneCanvasFrameTest {
    private val home = SceneRectPx(100, 100, 500, 300) // 400x200 home.

    private fun resolvedCenter(transform: SceneLayerTransform): Pair<Float, Float> {
        val quad = FloatArray(8)
        SceneInspector.homeQuad(home, transform, quad)
        return Pair(SceneTransformResolve.quadCenterX(quad), SceneTransformResolve.quadCenterY(quad))
    }

    @Test fun fitContainsAndCenters() {
        // min(1000/400, 1000/200) = 2.5 -> 250%.
        val fitted = SceneCanvasFrame.transformForFit(home, SceneLayerTransform.IDENTITY, 1000, 1000)
        assertEquals(250, fitted.scalePct)
        val (cx, cy) = resolvedCenter(fitted)
        assertEquals(500f, cx, 0.5f)
        assertEquals(500f, cy, 0.5f)
    }

    @Test fun fillCovers() {
        // max(800/400, 800/200) = 4 -> 400%.
        val filled = SceneCanvasFrame.transformForFill(home, SceneLayerTransform.IDENTITY, 800, 800)
        assertEquals(400, filled.scalePct)
        val (cx, cy) = resolvedCenter(filled)
        assertEquals(400f, cx, 0.5f)
        assertEquals(400f, cy, 0.5f)
    }

    @Test fun fullCanvasStraightensWhileFitFillPreserveRotation() {
        val rotated = SceneLayerTransform.IDENTITY.copy(rotDeg = 45)
        val full = SceneCanvasFrame.transformForFullCanvas(home, rotated, 800, 800)
        assertEquals(400, full.scalePct)
        assertEquals(0, full.normalizedRot())
        assertEquals(45, SceneCanvasFrame.transformForFit(home, rotated, 1000, 1000).normalizedRot())
        assertEquals(45, SceneCanvasFrame.transformForFill(home, rotated, 800, 800).normalizedRot())
    }

    @Test fun resetIsIdentity() {
        assertEquals(SceneLayerTransform.IDENTITY, SceneCanvasFrame.transformForReset())
    }

    @Test fun degenerateInputsAreClampedNoOps() {
        val wild = SceneLayerTransform(dxPx = 99999999, dyPx = -99999999, scalePct = 99999, rotDeg = 720)
        val zeroWide = SceneRectPx(100, 100, 100, 300)
        assertEquals(wild.clamped(), SceneCanvasFrame.transformForFit(zeroWide, wild, 1000, 1000))
        assertEquals(wild.clamped(), SceneCanvasFrame.transformForFill(home, wild, 0, 1000))
        assertEquals(wild.clamped(), SceneCanvasFrame.transformForFullCanvas(home, wild, 1000, -1))
    }

    @Test fun scaleCeilingEnforced() {
        // 10x10 home on 1000x1000 wants 10000% — clamped to 400%.
        val tiny = SceneRectPx(0, 0, 10, 10)
        assertEquals(
            MAX_LAYER_SCALE_PCT,
            SceneCanvasFrame.transformForFit(tiny, SceneLayerTransform.IDENTITY, 1000, 1000).scalePct
        )
        assertEquals(
            MAX_LAYER_SCALE_PCT,
            SceneCanvasFrame.transformForFill(tiny, SceneLayerTransform.IDENTITY, 1000, 1000).scalePct
        )
        assertEquals(
            MAX_LAYER_SCALE_PCT,
            SceneCanvasFrame.transformForFullCanvas(tiny, SceneLayerTransform.IDENTITY, 1000, 1000).scalePct
        )
    }

    @Test fun frameWritesRoundTripTheCodec() {
        val fitted = SceneCanvasFrame.transformForFit(home, SceneLayerTransform.IDENTITY, 1000, 1000)
        assertEquals(fitted, SceneLayerTransform.parse(fitted.encode()))
        val filled = SceneCanvasFrame.transformForFill(home, SceneLayerTransform.IDENTITY, 800, 800)
        assertEquals(filled, SceneLayerTransform.parse(filled.encode()))
        val full = SceneCanvasFrame.transformForFullCanvas(
            home, SceneLayerTransform.IDENTITY.copy(rotDeg = 30), 800, 800
        )
        assertEquals(full, SceneLayerTransform.parse(full.encode()))
    }

    @Test fun frameWritesAreDragFunnelStable() {
        // The activity funnel applies .clamped() to every write; frame
        // actions arrive pre-clamped, so a second clamp is a no-op and
        // inspector writes can never disagree with drag writes.
        val writes = listOf(
            SceneCanvasFrame.transformForFit(home, SceneLayerTransform.IDENTITY, 1000, 1000),
            SceneCanvasFrame.transformForFill(home, SceneLayerTransform.IDENTITY, 800, 800),
            SceneCanvasFrame.transformForFullCanvas(home, SceneLayerTransform.IDENTITY, 800, 800),
            SceneCanvasFrame.transformForReset()
        )
        assertTrue(writes.all { it.clamped() == it })
    }
}
