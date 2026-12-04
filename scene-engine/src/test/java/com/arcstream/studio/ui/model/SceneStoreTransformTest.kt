package com.arcstream.studio.ui.model

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Store-level transform tests.
 *
 * [SceneGeometryTest] proves the formulas; this proves the **operations** that call them. A preset is only
 * correct if it writes the rectangle the engine computed *and* leaves everything else alone, and that is a
 * property of the store, not of the arithmetic.
 */
class SceneStoreTransformTest {

    private fun storeWithScreen(aspect: SceneAspect = SceneAspect.VERTICAL): Pair<SceneStudioState, SceneState> {
        val store = SceneStudioState()
        val scene = store.active
        return store to scene
    }

    // SceneStudioState is constructed with a default scene; these tests use that scene.
    private fun scene(store: SceneStudioState) = store.active

    private fun screenLayer(store: SceneStudioState, displayAspect: Float? = null): SceneLayer {
        val s = scene(store)
        val layer = store.addLayer(s.id, SceneSourceKind.SCREEN, zone = SceneZone.CENTRE)
        requireNotNull(layer)
        if (displayAspect != null) store.setMediaAspect(s.id, layer.id, displayAspect)
        return scene(store).sources.first { it.id == layer.id }
    }

    @Test
    fun `a screen added to the middle third stays in the middle third`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 1080f / 2400f)
        // Adding a source then recording the capture's shape must not move it: the box is the composition.
        assertEquals("middle third starts at one third", 1f / 3f, layer.y, 0.02f)
        assertTrue("must not cover the frame", layer.h <= 0.34f)
    }

    @Test
    fun `full width on a 20 by 9 capture yields 1080 by 486 in a portrait scene`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.fillWidth(scene(store).id, layer.id)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals(1f, after.w, 0.0001f)
        assertEquals(486, (after.h * sc.height).roundToInt())
        assertEquals(2400f / 1080f, after.w * sc.width / (after.h * sc.height), 0.05f)
    }

    @Test
    fun `native size is the largest shape-preserving box, never the whole frame`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 1080f / 2400f)
        val sc: SceneAspect = scene(store).aspect
        store.fitNative(scene(store).id, layer.id, sc)
        val after = scene(store).sources.first { it.id == layer.id }
        assertTrue("a portrait display must not become a full-frame plate", after.w < 0.95f)
        assertEquals("full height when the picture is taller than the frame", 1f, after.h, 0.02f)
    }

    @Test
    fun `fill frame changes the presentation as well as the box`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 1080f / 2400f)
        val sc: SceneAspect = scene(store).aspect
        store.setFit(scene(store).id, layer.id, LayerFit.FIT)
        store.fillFrame(scene(store).id, layer.id)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals("covering means the picture fills, not letterboxes", LayerFit.FILL, after.fit)
        assertTrue("a portrait picture covering the frame overflows vertically", after.h >= 1f)
    }

    @Test
    fun `centre never changes the size`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.resizeLayer(scene(store).id, layer.id, 0.1f, 0.1f, 0.5f, 0.2f)
        val before = scene(store).sources.first { it.id == layer.id }
        store.centre(scene(store).id, layer.id)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals(before.w, after.w, 0f)
        assertEquals(before.h, after.h, 0f)
        assertEquals(0.5f, after.centreX, 0.0001f)
        assertEquals(0.5f, after.centreY, 0.0001f)
    }

    @Test
    fun `a locked layer rejects every transform`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.setLocked(scene(store).id, layer.id, true)
        store.moveLayer(scene(store).id, layer.id, 0.4f, 0.4f)
        store.resizeLayer(scene(store).id, layer.id, 0f, 0f, 0.2f, 0.2f)
        store.fillFrame(scene(store).id, layer.id)
        store.fitNative(scene(store).id, layer.id, sc)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals(layer.x, after.x, 0f)
        assertEquals(layer.w, after.w, 0f)
    }

    @Test
    fun `a broken rectangle is rejected instead of stored`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.resizeLayer(scene(store).id, layer.id, Float.NaN, 0f, 0.4f, 0.4f)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals("geometry must survive a NaN gesture", layer.x, after.x, 0f)
        store.moveLayer(scene(store).id, layer.id, Float.POSITIVE_INFINITY, 0f)
        assertEquals(layer.x, scene(store).sources.first { it.id == layer.id }.x, 0f)
    }

    @Test
    fun `deliberate off canvas framing survives`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 1f)
        val sc: SceneAspect = scene(store).aspect
        store.moveLayer(scene(store).id, layer.id, -0.15f, 0.9f)
        val after = scene(store).sources.first { it.id == layer.id }
        assertEquals(-0.15f, after.x, 0.001f)
        assertEquals(0.9f, after.y, 0.001f)
    }

    @Test
    fun `visibility and z-order are independent of geometry`() {
        val store = SceneStudioState()
        val first = screenLayer(store, displayAspect = 1f)
        val sc: SceneAspect = scene(store).aspect
        val second = requireNotNull(store.addLayer(scene(store).id, SceneSourceKind.IMAGE, zone = SceneZone.TOP))
        store.setVisible(scene(store).id, first.id, false)
        val hidden = scene(store).sources.first { it.id == first.id }
        assertFalse(hidden.visible)
        assertEquals("hiding must not move anything", first.x, hidden.x, 0f)

        // Z-order is list order: raising the first source puts it last.
        store.raiseLayer(scene(store).id, first.id)
        assertEquals(first.id, scene(store).sources.last().id)
        store.lowerLayer(scene(store).id, first.id)
        assertEquals(second.id, scene(store).sources.last().id)
        store.bringToFront(scene(store).id, first.id)
        assertEquals(first.id, scene(store).sources.last().id)
    }

    @Test
    fun `duplicating a layer keeps its transform and offsets the copy`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.resizeLayer(scene(store).id, layer.id, 0.2f, 0.2f, 0.6f, 0.2f)
        val original = scene(store).sources.first { it.id == layer.id }
        val copy = store.duplicateLayer(scene(store).id, layer.id)
        assertNotNull(copy)
        assertEquals(original.w, copy!!.w, 0f)
        assertEquals(original.h, copy.h, 0f)
        assertNotEquals(original.id, copy.id)
        assertTrue("a copy placed exactly on top is a copy you cannot grab", copy.x > original.x)
    }

    @Test
    fun `moving and resizing survives scene switches and save restore`() {
        val store = SceneStudioState()
        val firstSceneId = store.active.id
        val camera = requireNotNull(store.addLayer(firstSceneId, SceneSourceKind.CAMERA, zone = SceneZone.CENTRE))
        store.resizeLayer(firstSceneId, camera.id, 0.18f, 0.22f, 0.46f, 0.31f)
        store.moveLayer(firstSceneId, camera.id, 0.27f, 0.34f)
        val placed = requireNotNull(store.active.layer(camera.id))

        val second = store.create()
        val secondLayer = requireNotNull(store.addLayer(second.id, SceneSourceKind.TEXT, label = "Second scene"))
        store.select(firstSceneId)
        assertEquals(placed, requireNotNull(store.active.layer(camera.id)))
        store.select(second.id)
        assertEquals(secondLayer.id, store.active.sources.single().id)

        val restored = SceneStudioState().apply { restore(store.snapshot()) }
        restored.select(firstSceneId)
        val restoredCamera = requireNotNull(restored.active.layer(camera.id))
        assertEquals(placed, restoredCamera)
        assertEquals("camera order/selection is independent across scenes", camera.id, restored.active.sources.single().id)
    }

    @Test
    fun `switching the canvas keeps sources usable`() {
        val store = SceneStudioState()
        val layer = screenLayer(store, displayAspect = 2400f / 1080f)
        val sc: SceneAspect = scene(store).aspect
        store.setAspect(scene(store).id, SceneAspect.HORIZONTAL)
        val after = scene(store).sources.first { it.id == layer.id }
        assertTrue("a source must remain on the new canvas", after.x >= 0f && after.y >= 0f)
        assertTrue(after.w >= 0.06f && after.h >= 0.06f)
        assertEquals(SceneAspect.HORIZONTAL, scene(store).aspect)
    }
}
