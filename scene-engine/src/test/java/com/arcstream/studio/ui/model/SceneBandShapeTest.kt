package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The band-shape correction.
 *
 * This is the fix for the reported screenshot: a screen source placed in a band was given a **16:9 window** from the
 * kind's nominal shape, because no frame existed yet. A phone display is about 0.45 wide-to-tall, so `FIT` — which
 * must never distort — letterboxed a narrow picture inside that wide window and it read as a small thumbnail
 * floating in a large empty frame.
 *
 * The rules under test are narrow on purpose, because the previous version of this behaviour reshaped a source
 * every time a frame arrived and was reported as the app overruling the user:
 *
 *  - the correction runs **only** while the box is still the placeholder the add flow created;
 *  - it keeps the source **inside the third** the user chose;
 *  - it leaves `FILL` and `STRETCH` alone, where the full-width third is the intent;
 *  - it runs **once**: after the user resizes, the box is theirs.
 */
class SceneBandShapeTest {

    private fun state(): SceneStudioState = SceneStudioState().apply {
        // A clean canvas, so the band is genuinely free.
        clear(active.id)
    }

    @Test
    fun `portrait screen placed in a band fills the entire third as capture dimensions arrive`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        assertEquals(1f, layer.w, 0.001f)
        assertEquals(1f / 3f, layer.h, 0.001f)
        assertEquals(LayerFit.STRETCH, layer.fit)

        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)

        val shaped = requireNotNull(store.active.layer(layer.id))
        // A portrait capture covers the landscape band instead of being shrunk to a thumbnail inside it.
        assertEquals(1f / 3f, shaped.h, 0.001f)
        assertEquals(1f, shaped.w, 0.001f)
        assertEquals(0f, shaped.x, 0.001f)
        assertEquals(0f, shaped.y, 0.001f)
        assertEquals(LayerFit.STRETCH, shaped.fit)
    }

    @Test
    fun `portrait screen band remains one full width third with fill presentation`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.CENTRE))
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        val shaped = requireNotNull(store.active.layer(layer.id))

        assertEquals(1f, shaped.w, 0.001f)
        assertEquals(1f / 3f, shaped.h, 0.001f)
        assertEquals(1f / 3f, shaped.y, 0.001f)
        assertEquals(LayerFit.STRETCH, shaped.fit)
    }

    @Test
    fun `a landscape capture fills the complete selected band`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setMediaAspect(scene.id, layer.id, 2400f / 1080f)
        val shaped = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, shaped.w, 0.001f)
        assertEquals(1f / 3f, shaped.h, 0.001f)
        assertEquals(0f, shaped.y, 0.001f)
        assertEquals(LayerFit.STRETCH, shaped.fit)
    }

    @Test
    fun `stretch keeps the full-width third because covering the third is the intent`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setFit(scene.id, layer.id, LayerFit.STRETCH)
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        val shaped = requireNotNull(store.active.layer(layer.id))
        // Covering the third: full width, a full third tall, and the renderer stretches the picture to it.
        assertEquals(1f, shaped.w, 0.001f)
        assertEquals(1f / 3f, shaped.h, 0.001f)
    }

    @Test
    fun `a source the user has already sized is never reshaped`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        // The user drags it somewhere of their own choosing.
        store.resizeLayer(scene.id, layer.id, 0.1f, 0.1f, 0.5f, 0.2f)
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(0.1f, after.x, 0.001f)
        assertEquals(0.1f, after.y, 0.001f)
        assertEquals(0.5f, after.w, 0.001f)
        assertEquals(0.2f, after.h, 0.001f)
    }

    @Test
    fun `a locked source is never reshaped`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setLocked(scene.id, layer.id, true)
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        assertEquals(1f, requireNotNull(store.active.layer(layer.id)).w, 0.001f)
    }

    /**
     * The regression this record exists for.
     *
     * `stage` used to be *defined* as "full width, flush left", which a fresh band in the top third also is — so
     * pressing FIT on a source in a band moved it to the middle of the frame as a full-canvas plate.
     */
    @Test
    fun `choosing a fit on a fresh band keeps it in its third instead of promoting it to the stage`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        assertEquals(LayerPlacement.IN_BAND, layer.placement)

        store.setFit(scene.id, layer.id, LayerFit.FIT)

        val after = requireNotNull(store.active.layer(layer.id))
        // Still in the top third: not moved to the middle, not grown to the frame.
        assertEquals(0f, after.y, 0.02f)
        assertTrue("the band became a full-frame plate", after.h < 0.5f)
        assertEquals(1f, after.w, 0.001f)
    }

    /** Capture dimensions update the picture aspect without changing the portrait source's one-third transform. */
    @Test
    fun `a first portrait share remains a full width middle band after capture dimensions arrive`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        store.adoptDisplayShape(scene.id, layer.id, 1080f / 2400f)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, after.w, 0.001f)
        assertEquals(1f / 3f, after.h, 0.001f)
        assertEquals(0f, after.x, 0.001f)
        assertEquals(1f / 3f, after.y, 0.001f)
        assertEquals(LayerFit.STRETCH, after.fit)
    }

    @Test
    fun `a stage saved as a shaped box by an older build still adopts the display's shape`() {
        // The correction still has a live path: a scene written when the stage meant `fitInside` arrives with that
        // box, the placeholder matches, and the display's own shape can reshape it once — which is what that build
        // was trying to do anyway.
        val store = state()
        val scene = store.active
        // Exactly what the old stage produced: a 16:9 strip, full width, centred — the reported screenshot's box.
        val legacy = SceneLayer(
            id = "legacy_stage", label = "Screen", kind = SceneSourceKind.SCREEN,
            x = 0f, y = 0.3418f, w = 1f, h = 0.3164f,
            fit = LayerFit.FIT, // serialized by the older automatic full-frame default
            placement = LayerPlacement.STAGE
        )
        store.restore(
            SceneStore.Snapshot(
                scenes = listOf(scene.copy(sources = listOf(legacy))),
                activeSceneId = scene.id,
                sceneCounter = 1,
                layerCounter = 1
            )
        )
        store.setMediaAspect(scene.id, legacy.id, 1080f / 2400f)
        val after = requireNotNull(store.active.layer(legacy.id))
        // The 0.45 picture at full frame height: 0.8 wide, centred.
        assertEquals(0.8f, after.w, 0.01f)
        assertEquals(0.1f, after.x, 0.01f)
    }

    @Test
    fun `moving a source hands the box to the user, so a later frame shape cannot reshape it`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.moveLayer(scene.id, layer.id, 0.2f, 0.05f)
        assertEquals(null, requireNotNull(store.active.layer(layer.id)).placement)
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(0.2f, after.x, 0.001f)
        assertEquals(0.05f, after.y, 0.001f)
        assertEquals(1f, after.w, 0.001f)
    }

    @Test
    fun `a source saved before the placement was recorded still reads as a stage when it is full-frame`() {
        val scene = state().active
        val layer = SceneLayer(
            id = "legacy", label = "Screen", kind = SceneSourceKind.SCREEN,
            x = 0f, y = 0.3418f, w = 1f, h = 0.3164f,
            placement = null
        )
        assertTrue(layer.isStageIntent(scene))
    }

    @Test
    fun `a source saved before the placement was recorded is not called a stage when it is a band`() {
        val scene = state().active
        val layer = SceneLayer(
            id = "legacy-band", label = "Screen", kind = SceneSourceKind.SCREEN,
            x = 0f, y = 0.0085f, w = 1f, h = 0.3164f,
            placement = null
        )
        assertTrue("a 0.316-tall band in the top third is not the stage", !layer.isStageIntent(scene))
    }

    /**
     * An imported picture is `FIT` by default — it shows what is in it, undistorted — so reporting its shape is the
     * moment the band takes that shape, without the user asking for anything.
     *
     * This is the default the user corrected: `FILL` on arrival cropped the photo and left "stretch" as the only way
     * to fill a band, which is the wrong answer for both.
     */
    @Test
    fun `a picked portrait photo shapes its band on arrival, fitted and uncropped`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(
            store.addLayer(scene.id, SceneSourceKind.IMAGE, mediaUri = "content://photo", zone = SceneZone.BOTTOM)
        )
        val placeholder = requireNotNull(store.active.layer(layer.id))
        assertEquals(LayerPlacement.IN_BAND, placeholder.placement)
        assertEquals("a picture arrives fitted", LayerFit.FIT, placeholder.fit)

        store.setMedia(scene.id, layer.id, "content://photo", 3f / 4f)

        val after = requireNotNull(store.active.layer(layer.id))
        // A 0.75 photo in the bottom third of a 0.5625 canvas: full third height, 0.444 wide, centred, and fitted.
        assertEquals(LayerFit.FIT, after.fit)
        assertEquals(1f / 3f, after.h, 0.01f)
        assertEquals(0.4444f, after.w, 0.02f)
        // Still in the bottom third, where the user put it.
        assertTrue("the photo left the bottom third", after.y >= 2f / 3f - 0.01f)
    }

    @Test
    fun `the correction runs once, so a later resize survives a new frame shape`() {
        val store = state()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.TOP))
        store.setMediaAspect(scene.id, layer.id, 1080f / 2400f)
        val shaped = requireNotNull(store.active.layer(layer.id))
        // The display rotates: the shape changes, and the box must not follow it a second time.
        store.setMediaAspect(scene.id, layer.id, 2400f / 1080f)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(shaped.w, after.w, 0.001f)
        assertEquals(shaped.h, after.h, 0.001f)
        // The new shape is still recorded, so the renderer fits the picture inside the user's window.
        assertEquals(2400f / 1080f, after.effectiveAspect, 0.01f)
    }
}
