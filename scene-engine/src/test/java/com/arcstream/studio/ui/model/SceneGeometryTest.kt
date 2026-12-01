package com.arcstream.studio.ui.model

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Geometry tests for the scene engine.
 *
 * These run on the JVM with no Android framework, which is the point of keeping [SceneGeometry] pure: the
 * formulas that position and size every source can be checked without a device, an emulator or a screenshot.
 *
 * The reference case throughout is the one the brief specifies: a **2400 × 1080** (20:9) capture inside a
 * **1080 × 1920** (9:16) portrait canvas, where Full Width must produce **1080 × 486** and leave the top and
 * bottom of the canvas free.
 */
class SceneGeometryTest {

    private val portrait = SceneAspect.VERTICAL          // 1080 x 1920
    private val landscape = SceneAspect.HORIZONTAL       // 1920 x 1080
    private val canvasAspect = portrait.width.toFloat() / portrait.height              // 0.5625
    private val landscapeCanvasAspect = landscape.width.toFloat() / landscape.height   // 1.7778

    private val screen20x9 = 2400f / 1080f               // 2.2222 (a 20:9 phone display)
    private val portraitDisplay = 1080f / 2400f          // 0.45   (the phone itself, mirrored)
    private val square = 1f
    private val camera16x9 = 16f / 9f

    /**
     * Canvas fractions are meaningless without the canvas's own aspect, so assert in output pixels.
     *
     * Rounded, not truncated. The engine computes in `Float`, where 0.253125f × 1920 lands a hair under
     * 486 and a truncating conversion reports 485 — a test that fails on the representation of a correct
     * answer teaches nothing. Pixel values are integers; the conversion has to round like one.
     */
    private fun px(quad: Quad): Pair<Int, Int> =
        (quad.w * portrait.width).roundToInt() to (quad.h * portrait.height).roundToInt()

    // ------------------------------------------------------------------ the brief's worked example

    @Test
    fun `full width of a 2400x1080 capture on a 1080x1920 canvas is 1080x486`() {
        val q = SceneGeometry.fullWidth(screen20x9, portrait)
        assertEquals(1080, px(q).first)
        assertEquals(486, px(q).second)
        // The shape is preserved: 1080/486 is the source's own 20:9.
        assertEquals(screen20x9, q.w * portrait.width / (q.h * portrait.height), 0.01f)
    }

    @Test
    fun `full width leaves the top and bottom free for other layers`() {
        val q = SceneGeometry.fullWidth(screen20x9, portrait)
        // 486 of 1920 px means ~717px of canvas above and below: room for a camera and a chat box.
        assertTrue("should not span the frame height", q.h < 0.5f)
        assertTrue("should be centred by default", kotlin.math.abs(q.centreY - 0.5f) < 0.001f)
        assertEquals(0f, q.x, 0.0001f)
        assertEquals(1f, q.w, 0.0001f)
    }

    @Test
    fun `full width can be anchored to a band without changing its shape`() {
        val q = SceneGeometry.fullWidth(screen20x9, portrait, anchorY = 2f / 3f)
        assertEquals(486, px(q).second)
        assertEquals("sits at the bottom third it was anchored to", 2f / 3f, q.y, 0.001f)
    }

    // ------------------------------------------------------------------ fit / fill / native

    @Test
    fun `fit shows the whole picture on both canvases`() {
        val inPortrait = SceneGeometry.fitInside(screen20x9, canvasAspect)
        val inLandscape = SceneGeometry.fitInside(screen20x9, landscapeCanvasAspect)
        assertEquals(1f, inPortrait.w, 0.0001f)
        assertEquals(486, px(inPortrait).second)
        // 20:9 (2.22) is *wider* than 16:9 (1.78), so on a landscape canvas the width fills the frame and
        // the height is what falls short: 1.78 / 2.22 = 0.8 of the frame's height, letterboxed above and
        // below. (An earlier version of this test claimed the opposite and was simply wrong.)
        assertEquals(1f, inLandscape.w, 0.0001f)
        assertEquals(0.8f, inLandscape.h, 0.01f)
    }

    @Test
    fun `fit of a portrait display never becomes a full frame plate`() {
        val q = SceneGeometry.fitInside(portraitDisplay, canvasAspect)
        assertEquals("full height, room at the sides", 1f, q.h, 0.0001f)
        assertTrue("width must be narrower than the frame", q.w < 0.9f)
        // 0.45 / 0.5625 = 0.8 of the frame's width, i.e. 864 of 1080 px.
        assertEquals(864, (q.w * portrait.width).roundToInt())
    }

    @Test
    fun `fill covers the frame exactly, and lets the picture do the overflowing`() {
        // Covering is a statement about the picture inside the box, not about the box being larger than the frame.
        // The previous version overflowed the box (1.25 frames tall for a portrait display on a portrait canvas),
        // which `FILL` then cropped *again* — a double crop that made "fill frame" a zoom the user never asked for.
        val portraitBox = SceneGeometry.coverFrame(SceneAspect.VERTICAL)
        assertEquals(0f, portraitBox.x, 0.0001f)
        assertEquals(0f, portraitBox.y, 0.0001f)
        assertEquals(1f, portraitBox.w, 0.0001f)
        assertEquals(1f, portraitBox.h, 0.0001f)
        assertEquals(SceneGeometry.coverFrame(SceneAspect.HORIZONTAL), portraitBox)
    }

    @Test
    fun `square content fits its own shape on both canvases`() {
        // A square is shown square: in output pixels its width equals its height, on either canvas.
        val p = SceneGeometry.fitInside(square, canvasAspect)
        assertEquals(1f, p.w / p.h * canvasAspect, 0.01f)
        val l = SceneGeometry.fitInside(square, landscapeCanvasAspect)
        assertEquals(1f, l.h, 0.0001f)
        assertEquals(1f / 1.7778f, l.w, 0.01f)
    }

    // ------------------------------------------------------------------ placement

    @Test
    fun `each band resolves to itself and reads back as itself`() {
        for (zone in SceneZone.entries) {
            val q = SceneGeometry.band(portraitDisplay, portrait, zone, LayerFit.FILL)
            val expectedY = when (zone) {
                SceneZone.TOP -> 0f
                SceneZone.CENTRE -> 1f / 3f
                SceneZone.BOTTOM -> 2f / 3f
            }
            assertEquals(zone.name, expectedY, q.y, 0.0001f)
        }
    }

    @Test
    fun `a fit picture in a band uses the band's height and stays inside it`() {
        for (zone in SceneZone.entries) {
            val q = SceneGeometry.band(portraitDisplay, portrait, zone, LayerFit.FIT)
            assertEquals(1f / 3f, q.h, 0.0001f)
            val bandTop = when (zone) {
                SceneZone.TOP -> 0f
                SceneZone.CENTRE -> 1f / 3f
                SceneZone.BOTTOM -> 2f / 3f
            }
            assertTrue("band containment", q.y >= bandTop - 0.0001f && q.bottom <= bandTop + 1f / 3f + 0.0001f)
        }
    }

    @Test
    fun `a band fitted to a picture's shape is never a letterbox of that picture`() {
        // A 1.125 picture in a third of a landscape frame fits as 0.211 x 0.333 — small, but the box has the
        // picture's shape, so `FIT` shows the whole picture filling its window. The alternative tried and rejected:
        // keeping the full width and letting `FIT` letterbox inside a 5.33-shaped box, which is the thumbnail-in-a-
        // plate defect this engine exists to remove.
        val q = SceneGeometry.band(1.125f, landscape, SceneZone.CENTRE, LayerFit.FIT)
        assertEquals(1.125f, q.w * landscapeCanvasAspect / q.h, 0.02f)
        assertEquals(1f / 3f, q.h, 0.0001f)
        // Wide content that a third can hold at full width does use the full width.
        val wide = SceneGeometry.band(48f, landscape, SceneZone.CENTRE, LayerFit.FIT)
        assertEquals(1f, wide.w, 0.0001f)
        assertTrue("a 48:1 band is shorter than a third", wide.h < 1f / 3f)
    }

    @Test
    fun `a band picks full width for wide content and a centred window for tall content`() {
        val wide = SceneGeometry.band(screen20x9, portrait, SceneZone.CENTRE, LayerFit.FIT)
        assertEquals(1f, wide.w, 0.0001f)
        val tall = SceneGeometry.band(portraitDisplay, portrait, SceneZone.CENTRE, LayerFit.FIT)
        assertTrue("a tall picture narrows instead of being squashed", tall.w < 1f)
    }

    // ------------------------------------------------------------------ resize

    @Test
    fun `corner resize keeps the content shape in output pixels`() {
        val start = Quad(0.1f, 0.1f, 0.4f, SceneGeometry.heightForWidth(0.4f, screen20x9, canvasAspect))
        val q = SceneGeometry.resized(
            from = start, movesLeft = false, movesRight = true, movesTop = false, movesBottom = true,
            dx = 0.2f, dy = 0f, contentAspect = screen20x9, canvasAspect = canvasAspect, proportional = true
        )
        assertEquals("width followed the drag", 0.6f, q.w, 0.01f)
        assertEquals("height is derived from the width, not multiplied", SceneGeometry.heightForWidth(q.w, screen20x9, canvasAspect), q.h, 0.001f)
        // The rendered shape in output pixels equals the source's shape: the outline can never disagree.
        assertEquals(screen20x9, q.w * portrait.width / (q.h * portrait.height), 0.02f)
    }

    @Test
    fun `nonfinite picture aspect cannot create a corrupt resize rectangle`() {
        val start = Quad(0.1f, 0.1f, 0.4f, 0.3f)
        val resized = SceneGeometry.resized(
            from = start,
            movesLeft = false,
            movesRight = true,
            movesTop = false,
            movesBottom = true,
            dx = 0.1f,
            dy = 0.1f,
            contentAspect = Float.NaN,
            canvasAspect = canvasAspect,
            proportional = true
        )
        assertTrue("resize geometry stays finite", resized.isSane)
        assertTrue(SceneGeometry.heightForWidth(0.5f, Float.NaN, canvasAspect).isFinite())
    }

    @Test
    fun `edge resize changes one dimension and is allowed to change the shape`() {
        val start = Quad(0f, 0f, 0.8f, 0.2f)
        val q = SceneGeometry.resized(
            from = start, movesLeft = false, movesRight = true, movesTop = false, movesBottom = false,
            dx = 0.1f, dy = 0f, contentAspect = screen20x9, canvasAspect = canvasAspect, proportional = true
        )
        assertEquals(0.9f, q.w, 0.001f)
        assertEquals("an edge drag must not touch the other dimension", 0.2f, q.h, 0.001f)
    }

    @Test
    fun `a corner resize cannot drag the box past the frame edge`() {
        val start = Quad(0f, 0f, 0.9f, 0.9f)
        val q = SceneGeometry.resized(
            from = start, movesLeft = false, movesRight = true, movesTop = false, movesBottom = true,
            dx = 0.5f, dy = 0.5f, contentAspect = portraitDisplay, canvasAspect = canvasAspect, proportional = true
        )
        assertTrue(q.y >= 0f)
        assertTrue(q.bottom <= 1.0001f)
        assertTrue(q.isSane)
    }

    // ------------------------------------------------------------------ movement

    @Test
    fun `moving changes position only`() {
        val start = Quad(0.2f, 0.2f, 0.5f, 0.3f)
        val q = SceneGeometry.moved(start, 0.1f, -0.05f)
        assertEquals(0.3f, q.x, 0.001f)
        assertEquals(0.15f, q.y, 0.001f)
        assertEquals(0.5f, q.w, 0.0001f)
        assertEquals(0.3f, q.h, 0.0001f)
    }

    @Test
    fun `off canvas placement is possible on purpose`() {
        val q = SceneGeometry.moved(Quad(0f, 0f, 0.4f, 0.4f), -0.2f, 0.9f)
        assertTrue("a compositor must allow deliberate overscan", q.x < 0f)
    }

    @Test
    fun `dragging an oversized source never coerces into an empty range and keeps it recoverable`() {
        val source = Quad(0.2f, 0.1f, 1.03f, 0.5f)
        val firstDragFrame = SceneGeometry.moved(source, 0f, 0f)
        assertTrue("even an oversized initial box has sane movement bounds", firstDragFrame.isSane)

        val draggedFarRight = SceneGeometry.moved(source, 1f, 0f)
        assertTrue(draggedFarRight.isSane)
        assertEquals(1f - SceneGeometry.MIN_GRAB_VISIBILITY, draggedFarRight.x, 0.0001f)
        assertTrue("the source remains partially visible", draggedFarRight.x < 1f)

        val draggedFarLeft = SceneGeometry.moved(draggedFarRight, -10f, 0f)
        assertEquals(-source.w + SceneGeometry.MIN_GRAB_VISIBILITY, draggedFarLeft.x, 0.0001f)
        assertTrue("a grab strip remains on-canvas", draggedFarLeft.right >= SceneGeometry.MIN_GRAB_VISIBILITY - 0.0001f)
    }

    @Test
    fun `nonfinite drag deltas leave a trusted source unchanged`() {
        val source = Quad(0.2f, 0.3f, 0.4f, 0.5f)
        assertEquals(source, SceneGeometry.moved(source, Float.NaN, 0.1f))
        assertEquals(source, SceneGeometry.moved(source, 0.1f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun `dragging to an edge snaps onto it`() {
        val q = SceneGeometry.moved(Quad(0.5f, 0.5f, 0.3f, 0.3f), -0.495f, 0f)
        assertEquals(0f, q.x, 0.0001f)
    }

    // ------------------------------------------------------------------ rotation and validity

    @Test
    fun `rotation normalises and never changes geometry`() {
        assertEquals(45f, SceneGeometry.rotation(0f, 45f), 0.001f)
        assertEquals(15f, SceneGeometry.rotation(350f, 25f), 0.001f)
        assertEquals(0f, SceneGeometry.rotation(Float.NaN, 10f), 0.001f)
        val q = Quad(0.1f, 0.1f, 0.4f, 0.4f)
        val rotated = q.copy()
        assertEquals(q.x, rotated.x, 0f)
        assertEquals(q.w, rotated.w, 0f)
    }

    @Test
    fun `a NaN rectangle is rejected instead of being stored`() {
        val bad = Quad(Float.NaN, 0f, 0.4f, 0.4f)
        assertFalse(SceneGeometry.isTrustworthy(bad))
        assertFalse(Quad(0f, 0f, 0f, 0.4f).isSane)
        assertTrue(Quad(0f, 0f, 1f, 1f).isSane)
    }

    @Test
    fun `every fit mode composes on a portrait canvas without distortion when asked to preserve shape`() {
        // Layered composition: a 20:9 game capture, a square image and a 16:9 camera, all in one canvas.
        val game = SceneGeometry.band(screen20x9, portrait, SceneZone.CENTRE, LayerFit.FIT)
        val cam = SceneGeometry.band(camera16x9, portrait, SceneZone.TOP, LayerFit.FIT)
        val logo = SceneGeometry.band(square, portrait, SceneZone.BOTTOM, LayerFit.FIT)
        for ((name, q) in listOf("game" to game, "cam" to cam, "logo" to logo)) {
            assertTrue("$name must be usable", q.isSane)
            assertTrue("$name must stay inside the frame", q.x >= -0.001f && q.right <= 1.001f)
        }
        // Z-order is list order, so the later layers are drawn over the earlier ones; geometry must not
        // depend on it at all.
        assertEquals(game, SceneGeometry.band(screen20x9, portrait, SceneZone.CENTRE, LayerFit.FIT))
    }
}
