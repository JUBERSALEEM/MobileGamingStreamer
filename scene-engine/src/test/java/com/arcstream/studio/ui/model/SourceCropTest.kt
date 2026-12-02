package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The source framing engine: crop, zoom, pan, and the shape a cropped picture presents.
 *
 * These are the numbers the brief's worked example turns on: a portrait phone display, a landscape game inside it,
 * cropped to the game's band, then placed in a portrait broadcast frame so the game is large and readable rather
 * than a small picture inside a large window. Every assertion here is a value the two renderers both derive from,
 * so a test that pins the arithmetic pins the picture.
 */
class SourceCropTest {

    private val portrait = 1080f / 2400f

    private fun croppedPortal(): SourceFraming {
        // The middle 40 % of a portrait display: 1080 x 960 source pixels, i.e. a landscape band.
        val top = 0.30f
        return SourceFraming(SourceCrop(left = 0f, top = top, right = 1f, bottom = top + 0.40f))
    }

    // ------------------------------------------------------------------ the shape a crop presents

    @Test
    fun `cropping a portrait display to a landscape band makes a landscape picture`() {
        val crop = croppedPortal().crop
        val presented = crop.aspect * portrait
        // 1.0 x 0.40 of a 0.45 picture: 0.45 / 0.40 = 1.125 — landscape, and larger than 1.
        assertEquals(1.125f, presented, 0.001f)
        assertTrue("the cropped band must present as landscape", presented > 1f)
    }

    @Test
    fun `the whole picture presents the source's own shape`() {
        assertEquals(portrait, contentAspectOf(layer(crop = SourceCrop.WHOLE)), 0.0001f)
    }

    @Test
    fun `a square crop of a portrait display presents square`() {
        val crop = SourceCrop(left = 0f, top = 0.2f, right = 1f, bottom = 0.2f + portrait)
        assertEquals(1f, contentAspectOf(layer(crop = crop)), 0.01f)
    }

    @Test
    fun `live rotation recalculates the presented crop shape from the arriving frame aspect`() {
        val layer = layer(crop = croppedPortal().crop)
        assertEquals(1.125f, layer.croppedAspect, 0.001f)
        assertEquals(16f / 9f * layer.framing.crop.aspect, layer.contentAspectFor(16f / 9f), 0.001f)
    }

    @Test
    fun `a corrupt shape falls back to the kind's aspect instead of a NaN box`() {
        val layer = layer(crop = SourceCrop.WHOLE).copy(mediaAspect = 0f)
        assertEquals(SceneSourceKind.SCREEN.aspect, contentAspectOf(layer), 0.0001f)
    }

    // ------------------------------------------------------------------ crop + fit + box, together

    @Test
    fun `a cropped band fitted into a portrait frame is large, not a thumbnail`() {
        // The reported defect, quantified: FIT the uncropped display into a 1080-wide box and the picture gets 25 %
        // of the box; FIT the cropped band into the same box and the band fills its width.
        val boxW = 1080f
        val boxH = 608f
        val whole = FitMath.place(boxW, boxH, portrait, LayerFit.FIT)
        val cropped = cropFitRect(boxW, boxH, contentAspectOf(layer(crop = croppedPortal().crop)), LayerFit.FIT)
        // The display, fitted: a 274-pixel-wide sliver in a 1080-wide window — the screenshot's thumbnail.
        assertEquals(274f, whole.width, 2f)
        assertEquals(608f, whole.height, 2f)
        // The game band, fitted into the same window: height-limited, so it fills the window's height and is 684 wide.
        assertEquals(684f, cropped.width, 2f)
        assertEquals(608f, cropped.height, 2f)
        assertTrue("cropping must make the picture bigger, never smaller", cropped.width > whole.width * 2.4f)
    }

    @Test
    fun `cropping does not change the fit mode's meaning`() {
        // FILL of a cropped landscape band in a portrait box overflows vertically, exactly as FILL of any landscape
        // picture does. The crop changed the picture, not the presentation rule.
        val rect = cropFitRect(1080f, 1920f, 1.125f, LayerFit.FILL)
        // Cover: the box is portrait (0.5625) and the picture is landscape, so the width overflows instead — the
        // overflow is centred, half of it on each side.
        assertEquals(2160f, rect.width, 1f)
        assertEquals(1920f, rect.height, 1f)
        assertEquals(-540f, rect.left, 1f)
        assertTrue("the content must cover the whole box", rect.width >= 1080f && rect.height >= 1920f)
    }

    @Test
    fun `stretch still ignores the shape entirely`() {
        val rect = cropFitRect(400f, 400f, 1.125f, LayerFit.STRETCH)
        assertEquals(400f, rect.width, 0f)
        assertEquals(400f, rect.height, 0f)
    }

    // ------------------------------------------------------------------ zoom and pan

    @Test
    fun `zoom is the reciprocal of the crop's size, and starts at one`() {
        assertEquals(1f, SourceFraming.WHOLE.zoom, 0.0001f)
        assertEquals(2f, SourceFraming(SourceCrop(0.25f, 0.25f, 0.75f, 0.75f)).zoom, 0.0001f)
    }

    @Test
    fun `zooming keeps the framing centred, so it does not drift`() {
        val start = SourceFraming(SourceCrop(0.2f, 0.2f, 0.8f, 0.8f))
        val zoomed = start.zoomedTo(2f)
        assertEquals(start.crop.centreX, zoomed.crop.centreX, 0.001f)
        assertEquals(start.crop.centreY, zoomed.crop.centreY, 0.001f)
        // Zoom is absolute — a multiple of the **whole picture**, which is what the percentage readout means:
        // 2x is half the source on each axis, whatever window was framed before.
        assertEquals(0.5f, zoomed.crop.width, 0.001f)
        assertEquals(0.5f, zoomed.crop.height, 0.001f)
        // A zoom scales the window, it does not reshape it.
        assertEquals(start.crop.aspect, zoomed.crop.aspect, 0.001f)
        // And the reported zoom agrees with the window it produced.
        assertEquals(2f, zoomed.zoom, 0.001f)
    }

    @Test
    fun `panning past the edge slides the window to the border instead of shrinking it`() {
        val start = SourceFraming(SourceCrop(0.2f, 0.2f, 0.8f, 0.8f))
        val panned = start.pannedTo(-1f, -1f)
        assertEquals(0f, panned.crop.left, 0.0001f)
        assertEquals(0f, panned.crop.top, 0.0001f)
        // Size is untouched: a window that shrank against the edge would be a zoom the user did not ask for.
        assertEquals(start.crop.width, panned.crop.width, 0.0001f)
        assertEquals(start.crop.height, panned.crop.height, 0.0001f)
    }

    @Test
    fun `the zoom ceiling is the crop minimum, not a separate limit`() {
        val maxed = SourceFraming.WHOLE.zoomedTo(1000f)
        assertEquals(1f / SourceCrop.MIN_SPAN, maxed.zoom, 0.01f)
        assertEquals(SourceCrop.MIN_SPAN, maxed.crop.width, 0.001f)
    }

    // ------------------------------------------------------------------ totality

    @Test
    fun `a corrupt crop is clamped to a rectangle that still draws`() {
        val inverted = SourceCrop(left = 0.9f, top = 0.9f, right = 0.1f, bottom = 0.1f).sanitized()
        assertTrue(inverted.right > inverted.left)
        assertTrue(inverted.bottom > inverted.top)
        assertTrue(inverted.width >= SourceCrop.MIN_SPAN - 0.0001f)

        val outside = SourceCrop(left = -4f, top = -4f, right = 9f, bottom = 9f).sanitized()
        assertTrue(outside.isWhole)
    }

    @Test
    fun `crops compare by window, so a no-op framing writes nothing`() {
        assertTrue(SourceCrop.WHOLE.matches(SourceCrop(0f, 0f, 1f, 1f)))
        assertFalse(SourceCrop.WHOLE.matches(SourceCrop(0f, 0.1f, 1f, 1f)))
    }

    @Test
    fun `reset returns the whole picture and zoom one`() {
        val reset = croppedPortal().reset()
        assertTrue(reset.crop.isWhole)
        assertEquals(1f, reset.zoom, 0.0001f)
    }

    // ------------------------------------------------------------------ z-order and framing persistence

    @Test
    fun `send to back and bring to front move a source in one step`() {
        val store = SceneStudioState()
        val scene = store.active
        val first = requireNotNull(store.addLayer(scene.id, SceneSourceKind.IMAGE, zone = SceneZone.TOP))
        store.addLayer(scene.id, SceneSourceKind.IMAGE, zone = SceneZone.CENTRE)
        store.addLayer(scene.id, SceneSourceKind.IMAGE, zone = SceneZone.BOTTOM)
        // Newest is last, which is drawn on top — the compositor's own convention.
        assertEquals(first.id, store.active.sources.first().id)

        store.bringToFront(scene.id, first.id)
        assertEquals(first.id, store.active.sources.last().id)

        store.sendToBack(scene.id, first.id)
        assertEquals(first.id, store.active.sources.first().id)
        // Nothing was lost moving it.
        assertEquals(3, store.active.sources.size)
    }

    @Test
    fun `framing survives a duplicate, and a duplicate frames independently`() {
        val store = SceneStudioState()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setFraming(scene.id, layer.id, croppedPortal())

        val copy = requireNotNull(store.duplicateLayer(scene.id, layer.id))
        assertTrue(copy.id != layer.id)
        // Same window, so a duplicated source starts as the same picture.
        assertTrue(copy.framing.crop.matches(croppedPortal().crop))

        // Changing one does not change the other: a crop is per source, never shared.
        store.resetFraming(scene.id, copy.id)
        assertTrue(requireNotNull(store.active.layer(layer.id)).framing.crop.matches(croppedPortal().crop))
        assertTrue(requireNotNull(store.active.layer(copy.id)).framing.crop.isWhole)
    }

    @Test
    fun `a locked source does not take a new framing`() {
        val store = SceneStudioState()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setLocked(scene.id, layer.id, true)
        store.setFraming(scene.id, layer.id, croppedPortal())
        assertTrue(requireNotNull(store.active.layer(layer.id)).framing.crop.isWhole)
    }

    @Test
    fun `exact size keeps the centre and honours a proportional change`() {
        val store = SceneStudioState()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.IMAGE, zone = SceneZone.CENTRE))
        val centreBefore = layer.x + layer.w / 2f

        store.setLayerSize(scene.id, layer.id, 0.4f, 0.4f)

        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(0.4f, after.w, 0.001f)
        assertEquals(0.4f, after.h, 0.001f)
        assertEquals((centreBefore * 100).toInt(), ((after.x + after.w / 2f) * 100).toInt())
    }

    @Test
    fun `a typed size cannot produce a source too small to grab`() {
        val store = SceneStudioState()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.IMAGE, zone = SceneZone.TOP))
        store.setLayerSize(scene.id, layer.id, 0.001f, 0.001f)
        val after = requireNotNull(store.active.layer(layer.id))
        assertTrue(after.w >= SceneGeometry.MIN_SIZE - 0.0001f)
        assertTrue(after.h >= SceneGeometry.MIN_SIZE - 0.0001f)
    }

    // ------------------------------------------------------------------ background parity

    /**
     * The background's strength is one set of numbers both renderers read.
     *
     * This exists because they did not: the preview dimmed by `dim × 0.75` and washed by `tintAmount × 0.5` while the
     * compositor used the full values, so a background set to 40 % arrived on the stream at 30 %. Nothing about that
     * is visible in a unit test of either renderer — only in the fact that they must agree, which is what this pins.
     */
    @Test
    fun `dim and tint reach the encoder and the preview at their full set strength`() {
        val background = SceneBackground(mode = BackgroundMode.IMAGE, dim = 0.4f, tint = 0xFF00FF00, tintAmount = 0.3f)
        assertEquals(0.4f, background.effectiveDim, 0.0001f)
        assertEquals(0.3f, background.effectiveTintAlpha, 0.0001f)

        // No tint chosen means no wash, regardless of the amount left over from a previous choice.
        assertEquals(0f, SceneBackground(tint = null, tintAmount = 0.9f).effectiveTintAlpha, 0.0001f)
        // Out-of-range values cannot produce an alpha the renderer would have to guess about.
        assertEquals(1f, SceneBackground(dim = 3f).effectiveDim, 0.0001f)
    }

    @Test
    fun `the blur radius grows with strength and stays inside what a phone can draw`() {
        val off = SceneBackground(blur = 0f).blurRadiusFraction
        val full = SceneBackground(blur = 1f).blurRadiusFraction
        assertTrue("a zero blur must still be a blur, not a disc", off > 0f)
        assertTrue(full > off)
        // At 1080×1920 the full strength is a fraction of the 1080 edge, in the range a background wash needs.
        assertTrue(full * 1080f in 40f..120f)
        // Beyond the range, the strength clamps rather than escaping into a radius nothing can render.
        assertEquals(full, SceneBackground(blur = 4f).blurRadiusFraction, 0.0001f)
    }

    // ------------------------------------------------------------------ live capture honesty

    @Test
    fun `a frame that stops arriving is stalled, not live`() {
        assertEquals(
            LiveState.LIVE,
            liveStateOf(frameAtMillis = 1_000, stoppedReason = "", started = true, nowMillis = 1_200)
        )
        assertEquals(
            LiveState.STALLED,
            liveStateOf(frameAtMillis = 1_000, stoppedReason = "", started = true, nowMillis = 4_000)
        )
        // A stalled frame is still drawn, under a caption: it is the last truth about the display.
        assertTrue(LiveState.STALLED.drawsPicture)
    }

    @Test
    fun `a projection with no frames yet is starting, and one that ended is stopped`() {
        assertEquals(
            LiveState.STARTING,
            liveStateOf(frameAtMillis = null, stoppedReason = "", started = true, nowMillis = 0)
        )
        assertEquals(
            LiveState.STOPPED,
            liveStateOf(frameAtMillis = null, stoppedReason = "Display lost", started = true, nowMillis = 0)
        )
        assertFalse(LiveState.STARTING.drawsPicture)
        assertFalse(LiveState.NOT_SHARING.drawsPicture)
    }

    @Test
    fun `a stopped share is stopped even if its last frame is recent`() {
        assertEquals(
            LiveState.STOPPED,
            liveStateOf(frameAtMillis = 9_999, stoppedReason = "Revoked", started = true, nowMillis = 10_000)
        )
    }

    private fun layer(crop: SourceCrop): SceneLayer = SceneLayer(
        id = "screen",
        label = "Screen",
        kind = SceneSourceKind.SCREEN,
        x = 0f, y = 0f, w = 1f, h = 1f,
        mediaAspect = portrait,
        framing = SourceFraming(crop)
    )
}
