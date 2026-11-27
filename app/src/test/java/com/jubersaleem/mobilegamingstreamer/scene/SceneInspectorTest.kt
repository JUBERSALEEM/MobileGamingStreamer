package com.jubersaleem.mobilegamingstreamer.scene

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K4 inspector tests: numeric ↔ transform conversion, handle layout /
 * hit / drag math, selection resolution, animation composition, and
 * structural pins (inspector chrome lives in the editor only; all
 * writes flow through the shared K3 transform model).
 */
class SceneInspectorTest {
    private val rect = SceneRectPx(100, 100, 300, 200) // anchor center (200, 150), base 200x100

    private fun homeQuadOf(t: SceneLayerTransform): FloatArray {
        val out = FloatArray(8)
        SceneInspector.homeQuad(rect, t, out)
        return out
    }

    private fun assertQuadNear(message: String, expected: FloatArray, actual: FloatArray, eps: Float = 0.05f) {
        for (i in 0..7) {
            assertTrue(
                "$message corner $i expected ${expected[i]} but was ${actual[i]}",
                Math.abs(expected[i] - actual[i]) <= eps
            )
        }
    }

    // ---- parseInt ----

    @Test fun parseAcceptsValidInts() {
        assertEquals(42, SceneInspector.parseInt("42", -100, 100, 0))
        assertEquals(-7, SceneInspector.parseInt("  -7  ", -100, 100, 0))
    }

    @Test fun parseDegradesGarbageToFallback() {
        assertEquals(9, SceneInspector.parseInt("", -100, 100, 9))
        assertEquals(9, SceneInspector.parseInt("   ", -100, 100, 9))
        assertEquals(9, SceneInspector.parseInt("-", -100, 100, 9))
        assertEquals(9, SceneInspector.parseInt("12px", -100, 100, 9))
        assertEquals(9, SceneInspector.parseInt("99999999999999999999", -100, 100, 9))
    }

    @Test fun parseClampsToBounds() {
        assertEquals(100, SceneInspector.parseInt("1000", -100, 100, 0))
        assertEquals(-100, SceneInspector.parseInt("-1000", -100, 100, 0))
        assertEquals(100, SceneInspector.parseInt("1000", -100, 100, 9999))
    }

    // ---- selection ----

    @Test fun selectionSurvivesWhileLayerExists() {
        assertEquals("b", SceneInspector.resolveSelection(listOf("a", "b"), "b"))
        assertNull(SceneInspector.resolveSelection(listOf("a", "b"), null))
    }

    @Test fun selectionClearsWhenLayerGone() {
        assertNull(SceneInspector.resolveSelection(listOf("a"), "b"))
        assertNull(SceneInspector.resolveSelection(emptyList(), "b"))
    }

    // ---- center ----

    @Test fun centerKnownAnswer() {
        val t = SceneInspector.transformForCenter(rect, SceneLayerTransform.IDENTITY, 250f, 100f)
        assertEquals(50, t.dxPx)
        assertEquals(-50, t.dyPx)
        assertEquals(100, t.scalePct)
        assertEquals(0, t.rotDeg)
    }

    @Test fun centerPreservesScaleAndRotation() {
        val start = SceneLayerTransform(0, 0, 150, 45)
        val t = SceneInspector.transformForCenter(rect, start, 200f, 150f)
        assertEquals(0, t.dxPx)
        assertEquals(0, t.dyPx)
        assertEquals(150, t.scalePct)
        assertEquals(45, t.rotDeg)
    }

    @Test fun centerRoundTripsThroughHome() {
        val start = SceneLayerTransform(30, -20, 150, 45)
        val moved = SceneInspector.transformForCenter(rect, start, 230f, 130f)
        assertEquals(start, moved) // already home-centered there: identical
        val quad = homeQuadOf(moved)
        assertEquals(230f, SceneTransformResolve.quadCenterX(quad), 0.01f)
        assertEquals(130f, SceneTransformResolve.quadCenterY(quad), 0.01f)
    }

    @Test fun centerRejectsNonFinite() {
        val start = SceneLayerTransform(30, -20, 150, 45)
        assertEquals(start, SceneInspector.transformForCenter(rect, start, Float.NaN, 0f))
    }

    // ---- size ----

    @Test fun sizeFromWidthKnownAnswer() {
        val t = SceneInspector.transformForSize(rect, SceneLayerTransform.IDENTITY, 400, 200)
        assertEquals(200, t.scalePct)
        val (w, h) = SceneInspector.homeSizePx(homeQuadOf(t))
        assertEquals(400f, w, 0.5f)
        assertEquals(200f, h, 0.5f)
    }

    @Test fun sizeFromHeightWhenWidthUnchanged() {
        val t = SceneInspector.transformForSize(rect, SceneLayerTransform.IDENTITY, 200, 50)
        assertEquals(50, t.scalePct)
    }

    @Test fun sizeWidthWinsTies() {
        val t = SceneInspector.transformForSize(rect, SceneLayerTransform.IDENTITY, 400, 25)
        assertEquals(200, t.scalePct)
    }

    @Test fun sizeNoOpApplyIsIdentical() {
        val start = SceneLayerTransform(30, -20, 150, 45)
        val quad = homeQuadOf(start)
        val (w, h) = SceneInspector.homeSizePx(quad)
        val again = SceneInspector.transformForSize(rect, start, Math.round(w), Math.round(h))
        assertEquals(start, again)
    }

    @Test fun sizeIgnoresDegenerateRect() {
        val flat = SceneRectPx(100, 100, 100, 200)
        val start = SceneLayerTransform(30, -20, 150, 45)
        assertEquals(start, SceneInspector.transformForSize(flat, start, 400, 200))
    }

    // ---- frame / scale / rotation ----

    @Test fun frameKnownAnswer() {
        val t = SceneInspector.transformForFrame(rect, SceneLayerTransform.IDENTITY, 250f, 100f, 400, 200)
        assertEquals(50, t.dxPx)
        assertEquals(-50, t.dyPx)
        assertEquals(200, t.scalePct)
        assertEquals(0, t.rotDeg)
    }

    @Test fun frameNoOpApplyIsIdentical() {
        val start = SceneLayerTransform(30, -20, 150, 45)
        val quad = homeQuadOf(start)
        val (w, h) = SceneInspector.homeSizePx(quad)
        val again = SceneInspector.transformForFrame(
            rect, start,
            SceneTransformResolve.quadCenterX(quad), SceneTransformResolve.quadCenterY(quad),
            Math.round(w), Math.round(h)
        )
        assertEquals(start, again)
    }

    @Test fun scaleClampsToBounds() {
        assertEquals(400, SceneInspector.transformForScale(SceneLayerTransform.IDENTITY, 999).scalePct)
        assertEquals(1, SceneInspector.transformForScale(SceneLayerTransform.IDENTITY, -5).scalePct)
    }

    @Test fun rotationNormalizes() {
        assertEquals(270, SceneInspector.transformForRotation(SceneLayerTransform.IDENTITY, -90).rotDeg)
        assertEquals(90, SceneInspector.transformForRotation(SceneLayerTransform.IDENTITY, 450).rotDeg)
    }

    @Test fun aspectLockedUnderScaleAndRotation() {
        val t = SceneLayerTransform(30, -20, 200, 30)
        val (w, h) = SceneInspector.homeSizePx(homeQuadOf(t))
        assertEquals(2f, w / h, 1e-4f) // base 200x100 ratio preserved exactly
    }

    // ---- handles: layout ----

    @Test fun handleLayoutAxisKnownAnswer() {
        val layout = SceneInspector.handleLayout(homeQuadOf(SceneLayerTransform.IDENTITY))
        assertQuadNear("corners ride quad", homeQuadOf(SceneLayerTransform.IDENTITY), layout.cornersPx, 0f)
        assertEquals(200f, layout.topCenterXPx, 0f)
        assertEquals(100f, layout.topCenterYPx, 0f)
        // Up is (0,-1); halfH = 50 -> gap 25 + 48 = 73 above the top edge.
        assertEquals(200f, layout.rotateXPx, 0.01f)
        assertEquals(27f, layout.rotateYPx, 0.01f)
    }

    @Test fun handleLayoutFollowsRotation() {
        val quad = homeQuadOf(SceneLayerTransform(0, 0, 100, 90))
        val layout = SceneInspector.handleLayout(quad)
        // Rotate point sits on the up axis at the scaled gap distance.
        val upX = layout.topCenterXPx - (quad[0] + quad[2]) / 2f
        val upY = layout.topCenterYPx - (quad[1] + quad[3]) / 2f
        val upLen = Math.sqrt((upX * upX + upY * upY).toDouble()).toFloat()
        val dx = layout.rotateXPx - layout.topCenterXPx
        val dy = layout.rotateYPx - layout.topCenterYPx
        val dist = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
        val dot = (dx * upX + dy * upY) / (dist * upLen)
        assertTrue("rotate on up axis: $dot", dot > 0.999f)
        val (w, h) = SceneInspector.homeSizePx(quad)
        assertEquals(h / 2f * 0.5f + INSPECTOR_ROTATE_GAP_PX, dist, 0.05f)
        // Edge lengths are rotation-invariant: the inspector shows the
        // home frame (200x100 + 90 deg), not axis extents.
        assertEquals(200f, w, 0.5f)
        assertEquals(100f, h, 0.5f)
    }

    @Test fun handleLayoutDegenerateIsZero() {
        val bad = floatArrayOf(0f, 0f, 0f, 0f, Float.NaN, 0f, 0f, 0f)
        val layout = SceneInspector.handleLayout(bad)
        assertEquals(0f, layout.rotateXPx, 0f)
        assertEquals(0f, layout.cornersPx[0], 0f)
    }

    // ---- handles: hit ----

    @Test fun hitHandleFindsCornersAndRotate() {
        val layout = SceneInspector.handleLayout(homeQuadOf(SceneLayerTransform.IDENTITY))
        assertEquals(SceneInspectorHandle.CORNER_BL, SceneInspector.hitHandle(layout, 100f, 200f, 28f))
        assertEquals(SceneInspectorHandle.CORNER_BR, SceneInspector.hitHandle(layout, 300f, 200f, 28f))
        assertEquals(SceneInspectorHandle.CORNER_TL, SceneInspector.hitHandle(layout, 100f, 100f, 28f))
        assertEquals(SceneInspectorHandle.CORNER_TR, SceneInspector.hitHandle(layout, 300f, 100f, 28f))
        assertEquals(SceneInspectorHandle.ROTATE, SceneInspector.hitHandle(layout, 200f, 27f, 28f))
    }

    @Test fun hitHandleRotateWinsTies() {
        // Crowded layout (low zoom): rotate point inside a corner radius.
        val layout = SceneHandleLayout(
            floatArrayOf(0f, 40f, 40f, 40f, 0f, 0f, 40f, 0f),
            20f, 10f, 20f, 0f
        )
        assertEquals(SceneInspectorHandle.ROTATE, SceneInspector.hitHandle(layout, 20f, 10f, 30f))
    }

    @Test fun hitHandleMissAndGuards() {
        val layout = SceneInspector.handleLayout(homeQuadOf(SceneLayerTransform.IDENTITY))
        assertNull(SceneInspector.hitHandle(layout, 200f, 150f, 28f))
        assertNull(SceneInspector.hitHandle(layout, 100f, 200f, 0f))
        assertNull(SceneInspector.hitHandle(layout, Float.NaN, 200f, 28f))
    }

    // ---- handles: drag math ----

    @Test fun cornerDragDoublesAtDoubleDistance() {
        // Center (200,150), start corner BR (300,200); pointer twice as far.
        assertEquals(
            200,
            SceneInspector.scaleForCornerDrag(200f, 150f, 300f, 200f, 100, 400f, 250f)
        )
    }

    @Test fun cornerDragClampsAndDegrades() {
        assertEquals(
            400,
            SceneInspector.scaleForCornerDrag(200f, 150f, 300f, 200f, 100, 4000f, 2500f)
        )
        assertEquals(
            1,
            SceneInspector.scaleForCornerDrag(200f, 150f, 300f, 200f, 100, 200f, 150f)
        )
        // Degenerate start (corner == center) keeps the start scale.
        assertEquals(
            123,
            SceneInspector.scaleForCornerDrag(200f, 150f, 200f, 150f, 123, 400f, 250f)
        )
    }

    @Test fun rotateDragQuarterTurnKnownAnswer() {
        val startAngle = SceneInspector.pointerAngleDeg(200f, 150f, 200f, 77f)
        assertEquals(-90f, startAngle, 0.01f)
        // Handle travels top -> right: +90 visually clockwise.
        assertEquals(90, SceneInspector.rotationForRotateDrag(200f, 150f, startAngle, 0, 273f, 150f))
    }

    @Test fun rotateDragWrapsAndDegrades() {
        val startAngle = SceneInspector.pointerAngleDeg(0f, 0f, 0f, -100f)
        // +30 from 350 wraps to 20.
        val wrapped = SceneInspector.rotationForRotateDrag(
            0f, 0f, startAngle, 350,
            50f, -86.6f
        )
        assertTrue("wrapped=$wrapped", wrapped in 18..22)
        assertEquals(350, SceneInspector.rotationForRotateDrag(0f, 0f, startAngle, 350, Float.NaN, 0f))
    }

    // ---- animation composition (inspector writes ride the same core) ----

    @Test fun inspectorWritesComposeWithAnimation() {
        val edited = SceneInspector.transformForFrame(rect, SceneLayerTransform.IDENTITY, 250f, 100f, 400, 200)
        val anim = SceneAnimTransform(10f, 0f, 1f, 0.5f, 0f)
        val quad = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(rect, edited, anim, quad)
        for (v in quad) assertTrue(v.isFinite())
        // Animation actually applied: differs from the static home quad.
        val home = homeQuadOf(edited)
        var same = true
        for (i in 0..7) if (Math.abs(quad[i] - home[i]) > 0.01f) same = false
        assertFalse(same)
        // Identity animation reproduces the home exactly.
        val rest = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(rect, edited, SceneAnimTransform.IDENTITY, rest)
        assertQuadNear("resting anim is home", home, rest, 0f)
    }

    @Test fun codecWritesV10() {
        // K4 shipped on v8 with no model fields of its own; K5
        // deliberately bumped to v9 for `locked` (migration pinned in
        // SceneLayerOrgTest); R4 bumps to v10 for `altPlacement`
        // (migration pinned in SceneLayerPlacementTest). Inspector
        // writes ride the same token.
        assertEquals("v10", SceneConfigCodec.VERSION)
        val edited = SceneInspector.transformForFrame(rect, SceneLayerTransform.IDENTITY, 250f, 100f, 400, 200)
        assertEquals(edited, SceneLayerTransform.parse(edited.encode()))
    }

    // ---- structural pins ----

    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("inspector structure test cannot find $relativeMainPath")
        return file.readText()
    }

    /**
     * R1: the old single scene page is decomposed into the studio/
     * package — structural pins now read the whole UI tree
     * (concatenated). WHAT is asserted never changed, only the
     * locus widened from one file to the package.
     */
    private fun studioUi(): String {
        val candidates = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/studio"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio")
        )
        val dir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("studio structure test cannot find studio/")
        return source("java/com/jubersaleem/mobilegamingstreamer/ArcstreamActivityBridge.kt") + dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .sortedBy { it.path }.joinToString("\n") { it.readText() }
    }

    private fun compositorGl(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt")

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun previewBoxes(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/ScenePreviewBoxes.kt")

    private fun activity(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")

    @Test fun inspectorLivesInEditor() {
        // R8 unified the composable into LayerInspectorSheet (the
        // R1 LayerInspectorPanel plus the resurrected row detail
        // sections); the wiring assertions are unchanged.
        assertTrue(studioUi().contains("ArcstreamLayerTransformControls("))
        assertTrue(studioUi().contains("SceneInspector.transformForScale"))
        assertTrue(studioUi().contains("SceneInspector.transformForRotation"))
    }

    @Test fun inspectorWritesSameModel() {
        // The inspector must reuse the K3 write funnel (absolute
        // transform writes), never a parallel geometry path.
        assertTrue(studioUi().contains("onUpdateLayerTransform"))
        assertFalse(studioUi().contains("inspectorTransformPath"))
    }

    @Test fun inspectorChromeStaysInEditor() {
        for (body in listOf(compositorGl(), service(), previewBoxes(), activity())) {
            assertFalse(body.contains("SceneInspectorHandle"))
            assertFalse(body.contains("LayerInspector"))
            assertFalse(body.contains("INSPECTOR_HANDLE_TOUCH_PX"))
        }
    }
}
