package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A scene's default composition, and the geometry that follows its framing.
 *
 * The screenshots showed two separate faults that compounded into one unreadable canvas:
 *
 *  1. the **default was a band**, not a filled frame, so the first source a user added arrived as a strip in one
 *     third of the canvas;
 *  2. every geometry command shaped the window from the source's **own** aspect, ignoring the framing the user had
 *     applied — so a portrait display framed down to its landscape game band was still given a 0.46-shaped window,
 *     and in landscape that window was 9 % of the frame wide.
 *
 * These tests pin both: the first picture on an empty canvas is full bleed, a second one is a band, and all four
 * geometry commands follow the **cropped** shape.
 */
class SceneFramingDefaultTest {

    private val portraitAspect = SceneAspect.VERTICAL.width.toFloat() / SceneAspect.VERTICAL.height
    private val landscapeAspect = SceneAspect.HORIZONTAL.width.toFloat() / SceneAspect.HORIZONTAL.height

    /** A 664 x 1440 screen capture — the picture in the screenshots. */
    private val captureAspect = 664f / 1440f
    /** Its landscape game band: 0.41 of the height, which of a 0.461 capture presents 1.125 wide-to-tall. */
    private val gameBand = SourceFraming(SourceFraming().croppedAround(0.5f, 0.5f, 1f, 0.41f))
    private val bandAspect = captureAspect / 0.41f

    private fun state(aspect: SceneAspect = SceneAspect.VERTICAL): SceneStudioState =
        SceneStudioState().apply {
            clear(active.id)
            setAspect(active.id, aspect)
        }

    private fun framedScreen(aspect: SceneAspect): Pair<SceneStudioState, SceneLayer> {
        val store = state(aspect)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
        // Geometry-focused tests start from an explicit full-frame source; the default portrait layout is separately
        // asserted as a centred full-width band in SceneShareDefaultTest.
        store.adoptDisplayShape(store.active.id, layer.id, captureAspect)
        store.fillFrame(store.active.id, layer.id)
        store.setFraming(store.active.id, layer.id, gameBand)
        return store to requireNotNull(store.active.layer(layer.id))
    }

    // ------------------------------------------------------------------ defaults

    @Test
    fun `the first picture on an empty canvas fills the frame`() {
        // A picture with a known shape — an imported image. A screen share is covered by SceneShareDefaultTest, because
        // a capture has no shape until it produces frames.
        val store = state()
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE))
        val placed = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, placed.x, 0.001f)
        assertEquals(0f, placed.y, 0.001f)
        assertEquals(1f, placed.w, 0.001f)
        assertEquals(1f, placed.h, 0.001f)
        assertEquals(LayerPlacement.STAGE, placed.placement)
        // And filled, not fitted: `FIT` in a full-frame box is a letterboxed picture inside a plate.
        assertEquals(LayerFit.FILL, placed.fit)
        assertEquals(1f, placed.w, 0.001f)
    }

    @Test
    fun `a first image covers the frame instead of being cropped twice`() {
        for (aspect in listOf(SceneAspect.VERTICAL, SceneAspect.HORIZONTAL)) {
            val store = state(aspect)
            val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE))
            val placed = requireNotNull(store.active.layer(layer.id))
            assertEquals("image covers the frame on ${aspect.name}", 1f, placed.w, 0.001f)
            assertEquals("image covers the frame on ${aspect.name}", 1f, placed.h, 0.001f)
            // Cover, not stretch: the box is the canvas and `FILL` keeps the picture's own shape, cropping the
            // overflow. The box must **not** overflow with it — that was the double crop.
            assertEquals(LayerFit.FILL, placed.fit)
        }
    }

    @Test
    fun `a second picture arrives as a band, so adding a layer never steals the frame`() {
        val store = state()
        val first = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE))
        val second = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.CAMERA))
        val placedFirst = requireNotNull(store.active.layer(first.id))
        val placedSecond = requireNotNull(store.active.layer(second.id))
        assertEquals("the first source keeps the frame", 1f, placedFirst.w, 0.001f)
        assertTrue("the second is a band, not the frame", placedSecond.h < 1f)
        assertEquals(LayerPlacement.IN_BAND, placedSecond.placement)
    }

    @Test
    fun `removing the last source makes the next one full bleed again`() {
        val store = state()
        val first = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE))
        store.removeLayer(store.active.id, first.id)
        val second = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.CAMERA))
        assertEquals(1f, requireNotNull(store.active.layer(second.id)).w, 0.001f)
    }

    // ------------------------------------------------------- geometry follows the framing

    @Test
    fun `fill frame covers the canvas with the cropped shape, not the capture's shape`() {
        for ((aspect, canvas) in listOf(SceneAspect.VERTICAL to portraitAspect, SceneAspect.HORIZONTAL to landscapeAspect)) {
            val (store, layer) = framedScreen(aspect)
            store.fillFrame(store.active.id, layer.id)
            val box = requireNotNull(store.active.layer(layer.id))
            val boxAspect = box.w * aspect.width / (box.h * aspect.height)  // the shape the box presents
            // The box is the canvas, and the picture inside it is the game band — never squashed, never letterboxed.
            assertEquals(1f, box.w, 0.001f)
            assertEquals(1f, box.h, 0.001f)
            // The recovered region is 1.125 wide-to-tall, and `FILL` inside a frame-shaped box crops rather than
            // stretching, so the shape the box presents is the frame's while the picture keeps its own.
            assertEquals("the box is the frame on ${aspect.name}", canvas, boxAspect, 0.02f)
            assertEquals(LayerFit.FILL, box.fit)
        }
    }

    @Test
    fun `fit to third on a landscape canvas shapes the band to the picture, not to the capture`() {
        val (store, layer) = framedScreen(SceneAspect.HORIZONTAL)
        store.setFit(store.active.id, layer.id, LayerFit.FIT)
        store.fitToThird(store.active.id, layer.id, SceneZone.CENTRE)
        val box = requireNotNull(store.active.layer(layer.id))
        // From the capture's own 0.461 aspect the old shaping gave 0.086 of the width — narrower than a phone icon.
        // From the band's 1.125 the fitted third is 0.211, and its box has the picture's shape, so nothing is
        // letterboxed inside it.
        assertEquals((1f / 3f) * bandAspect / landscapeAspect, box.w, 0.01f)
        assertEquals(1f / 3f, box.h, 0.001f)
        assertTrue("the defect was 8.6 % wide", box.w > 0.15f)
    }

    @Test
    fun `fit to third on a portrait canvas shapes the band to the picture, not to the capture`() {
        val (store, layer) = framedScreen(SceneAspect.VERTICAL)
        store.setFit(store.active.id, layer.id, LayerFit.FIT)
        store.fitToThird(store.active.id, layer.id, SceneZone.CENTRE)
        val box = requireNotNull(store.active.layer(layer.id))
        // Measured before the fix: 0.273 wide ("27% wide · 33% tall"). A 1.125 band in a third of a 0.5625 frame is
        // 0.667 wide, height-bound, with the picture's own shape.
        assertEquals((1f / 3f) * bandAspect / portraitAspect, box.w, 0.01f)
        assertEquals(1f / 3f, box.h, 0.001f)
    }

    @Test
    fun `fit native sizes to the cropped shape and cannot exceed the canvas`() {
        val (store, layer) = framedScreen(SceneAspect.VERTICAL)
        store.fitNative(store.active.id, layer.id, SceneAspect.VERTICAL)
        val box = requireNotNull(store.active.layer(layer.id))
        // The old shaping fed this command the capture's own 0.461 aspect, which made the box full width and 1.22
        // frames tall — a source taller than the canvas. Bounded on both axes now, and fed the band's shape.
        //
        // Native size asks to see the whole picture, so the fit becomes `FIT` — and a 1.125 band fitted inside a
        // 0.5625 portrait frame is bound by the frame's **width**: full width, and the band's own height from it.
        assertEquals(LayerFit.FIT, box.fit)
        assertEquals(1f, box.w, 0.01f)
        assertEquals(portraitAspect / bandAspect, box.h, 0.01f)
    }

    @Test
    fun `fill width spans the canvas and takes the band's height`() {
        val (store, layer) = framedScreen(SceneAspect.VERTICAL)
        store.fillWidth(store.active.id, layer.id)
        val box = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, box.x, 0.001f)
        assertEquals(1f, box.w, 0.001f)
        // A band about 1.125 wide in a 0.5625 frame is about half the frame's height. From the capture's own shape
        // it would have been a quarter.
        assertEquals(portraitAspect / bandAspect, box.h, 0.01f)
        assertEquals((1f - portraitAspect / bandAspect) / 2f, box.y, 0.01f)
    }

    // ------------------------------------------------------- the one-tap match

    @Test
    fun `matching the canvas finds a window that presents the canvas's shape`() {
        for (aspect in listOf(SceneAspect.VERTICAL, SceneAspect.HORIZONTAL)) {
            val source = SourceFraming().toAspect(aspect.width.toFloat() / aspect.height, captureAspect)
            val presented = source.crop.width / source.crop.height * captureAspect
            assertEquals(
                "matched window presents the canvas shape on ${aspect.name}",
                aspect.width.toFloat() / aspect.height,
                presented,
                0.01f
            )
            assertTrue(
                "the window is inside the picture",
                source.crop.right <= 1f + 0.0001f && source.crop.bottom <= 1f + 0.0001f
            )
        }
    }

    @Test
    fun `matching the canvas then fills the frame, so the tap is complete`() {
        val store = state(SceneAspect.HORIZONTAL)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
        store.adoptDisplayShape(store.active.id, layer.id, captureAspect)
        store.matchFramingToCanvas(store.active.id, layer.id)
        val box = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, box.w, 0.001f)
        assertEquals(1f, box.h, 0.001f)
        val presented = box.framing.crop.width / box.framing.crop.height * captureAspect
        assertEquals("the picture in the frame has the frame's shape", landscapeAspect, presented, 0.02f)
    }

    @Test
    fun `matching the canvas leaves a locked source alone`() {
        val store = state(SceneAspect.HORIZONTAL)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
        store.adoptDisplayShape(store.active.id, layer.id, captureAspect)
        store.setLocked(store.active.id, layer.id, true)
        store.matchFramingToCanvas(store.active.id, layer.id)
        assertTrue(requireNotNull(store.active.layer(layer.id)).framing.crop.isWhole)
    }

    @Test
    fun `matching a source that is already the canvas's shape changes nothing visible`() {
        val store = state(SceneAspect.VERTICAL)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
        store.adoptDisplayShape(store.active.id, layer.id, portraitAspect)
        store.fillFrame(store.active.id, layer.id)
        store.matchFramingToCanvas(store.active.id, layer.id)
        val box = requireNotNull(store.active.layer(layer.id))
        assertTrue("nothing to crop when the picture already matches", box.framing.crop.isWhole)
        assertEquals(1f, box.w, 0.001f)
        assertEquals(1f, box.h, 0.001f)
    }
}
