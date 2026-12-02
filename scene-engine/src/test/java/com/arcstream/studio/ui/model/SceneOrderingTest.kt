package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Paint order, and what the two edge commands do to it.
 *
 * Sources are drawn in list order, so the **last** entry is on top. "Bring to front" and "send to back" exist
 * because stepping a source past ten others one tap at a time is not a control. The properties that matter are that
 * they move the source and nothing else — no geometry, no fit, no framing, no other source's position in the stack —
 * and that they are idempotent, because a control that reorders the stack again when nothing is behind it is a
 * control that quietly changes the composition.
 */
class SceneOrderingTest {

    private fun sceneWithThree(): Pair<SceneStudioState, List<SceneLayer>> {
        val store = SceneStudioState().apply { clear(active.id) }
        val id = store.active.id
        val screen = requireNotNull(store.addLayer(id, SceneSourceKind.SCREEN))
        val camera = requireNotNull(store.addLayer(id, SceneSourceKind.CAMERA))
        val image = requireNotNull(store.addLayer(id, SceneSourceKind.IMAGE))
        return store to listOf(screen, camera, image)
    }

    private fun order(store: SceneStudioState): List<String> = store.active.sources.map { it.id }

    @Test
    fun `a source brought to the front is drawn last, above everything`() {
        val (store, layers) = sceneWithThree()
        val id = store.active.id
        val moved = layers.first().id
        store.bringToFront(id, moved)
        assertEquals(moved, order(store).last())
    }

    @Test
    fun `overlapping sources resolve the same topmost layer for paint and pointer z order`() {
        val (store, layers) = sceneWithThree()
        val sceneId = store.active.id
        val plan = SceneRenderPlan.of(store.active, 1920, 1080)
        assertEquals(layers.map { it.id }, plan.layers.map { it.layer.id })
        assertEquals("the last painted source is the topmost pointer target", layers.last().id, plan.layers.last().layer.id)

        store.bringToFront(sceneId, layers.first().id)
        val raisedPlan = SceneRenderPlan.of(store.active, 1920, 1080)
        assertEquals(layers.first().id, raisedPlan.layers.last().layer.id)
    }

    @Test
    fun `a source sent to the back is drawn first, behind everything but the background`() {
        val (store, layers) = sceneWithThree()
        val id = store.active.id
        store.sendToBack(id, layers.last().id)
        assertEquals(layers.last().id, order(store).first())
        // The relative order of the sources that did not move is untouched.
        assertEquals(listOf(layers[0].id, layers[1].id), order(store).drop(1))
    }

    @Test
    fun `the edge commands are idempotent`() {
        val (store, layers) = sceneWithThree()
        val id = store.active.id
        store.bringToFront(id, layers.last().id)
        val afterFirst = order(store)
        store.bringToFront(id, layers.last().id)
        assertEquals(afterFirst, order(store))

        store.sendToBack(id, layers.first().id)
        val afterBack = order(store)
        store.sendToBack(id, layers.first().id)
        assertEquals(afterBack, order(store))
    }

    @Test
    fun `reordering never touches what a source shows or where it sits`() {
        val (store, layers) = sceneWithThree()
        val id = store.active.id
        val before = requireNotNull(store.active.layer(layers[1].id))
        store.sendToBack(id, layers[1].id)
        store.bringToFront(id, layers[1].id)
        val after = requireNotNull(store.active.layer(layers[1].id))
        // The whole layer, not a few fields: a paint-order command must not be able to change presentation either.
        assertEquals(before, after)
    }

    @Test
    fun `an unknown scene or source is ignored rather than throwing`() {
        val (store, layers) = sceneWithThree()
        val before = order(store)
        store.bringToFront("no-such-scene", layers.first().id)
        store.sendToBack(store.active.id, "no-such-layer")
        assertEquals(before, order(store))
    }
}
