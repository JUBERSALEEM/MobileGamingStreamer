package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The primary live screen layer is a responsive scene source, not a full-display preview widget. */
class SceneShareDefaultTest {

    @Test
    fun `image stretch expands short image to its assigned band`() {
        val store = empty()
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE, zone = SceneZone.TOP))
        store.setFit(store.active.id, layer.id, LayerFit.FIT)
        store.setFit(store.active.id, layer.id, LayerFit.STRETCH)
        val stretched = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, stretched.y, .001f)
        assertEquals(1f, stretched.w, .001f)
        assertEquals(1f / 3f, stretched.h, .001f)
    }

    @Test
    fun `image stage stretch fills full frame instead of keeping fit box`() {
        val store = empty(SceneAspect.HORIZONTAL)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.IMAGE))
        store.setFit(store.active.id, layer.id, LayerFit.FIT)
        store.setFit(store.active.id, layer.id, LayerFit.STRETCH)
        val stretched = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, stretched.y, .001f)
        assertEquals(1f, stretched.w, .001f)
        assertEquals(1f, stretched.h, .001f)
    }

    private val displayAspect = 1080f / 2400f

    private fun empty(aspect: SceneAspect = SceneAspect.VERTICAL): SceneStudioState =
        SceneStudioState().apply {
            clear(active.id)
            setAspect(active.id, aspect)
        }

    @Test
    fun `portrait screen share is one filled centre band with no letterbox`() {
        val store = empty(SceneAspect.VERTICAL)
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))

        assertEquals(LayerPlacement.RESPONSIVE_SCREEN, layer.placement)
        assertEquals(0f, layer.x, 0.001f)
        assertEquals(1f / 3f, layer.y, 0.001f)
        assertEquals(1f, layer.w, 0.001f)
        assertEquals(1f / 3f, layer.h, 0.001f)
        assertEquals(LayerFit.STRETCH, layer.fit)
        assertEquals(BackgroundMode.BLUR, store.active.background.mode)

        // A portrait capture reports its own pixel aspect, but must not turn the layer into a narrow portrait box.
        store.adoptDisplayShape(scene.id, layer.id, displayAspect)
        val live = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, live.x, 0.001f)
        assertEquals(1f / 3f, live.y, 0.001f)
        assertEquals(1f, live.w, 0.001f)
        assertEquals(1f / 3f, live.h, 0.001f)
        assertEquals(LayerFit.STRETCH, live.fit)
        assertEquals(displayAspect, requireNotNull(live.mediaAspect), 0.001f)
    }

    @Test
    fun `explicit portrait screen placement is honoured as the selected third`() {
        val store = empty(SceneAspect.VERTICAL)
        val scene = store.active
        val layer = requireNotNull(
            store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.CENTRE)
        )
        assertEquals(LayerPlacement.IN_BAND, layer.placement)
        assertEquals(1f, layer.w, 0.001f)
        assertEquals(1f / 3f, layer.h, 0.001f)
        assertEquals(1f / 3f, layer.y, 0.001f)
        assertEquals(LayerFit.STRETCH, layer.fit)
        assertEquals(BackgroundMode.BLUR, store.active.background.mode)
    }

    @Test
    fun `untouched portrait centre screen band follows canvas orientation automatically`() {
        val store = empty(SceneAspect.VERTICAL)
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN, zone = SceneZone.CENTRE))
        assertEquals(LayerPlacement.IN_BAND, layer.placement)
        assertEquals(1f / 3f, layer.y, 0.001f)

        // This exact default center band is the legacy portrait screen preset. Switching to landscape
        // promotes it to a full-frame responsive screen; switching back restores the requested center band.
        val revisionBeforeAspectChange = store.revision
        store.setAspect(scene.id, SceneAspect.HORIZONTAL)
        assertEquals(revisionBeforeAspectChange + 1, store.revision)
        var current = requireNotNull(store.active.layer(layer.id))
        assertEquals(LayerPlacement.RESPONSIVE_SCREEN, current.placement)
        assertEquals(0f, current.x, 0.001f)
        assertEquals(0f, current.y, 0.001f)
        assertEquals(1f, current.w, 0.001f)
        assertEquals(1f, current.h, 0.001f)

        store.setAspect(scene.id, SceneAspect.VERTICAL)
        current = requireNotNull(store.active.layer(layer.id))
        assertEquals(LayerPlacement.RESPONSIVE_SCREEN, current.placement)
        assertEquals(0f, current.x, 0.001f)
        assertEquals(1f / 3f, current.y, 0.001f)
        assertEquals(1f, current.w, 0.001f)
        assertEquals(1f / 3f, current.h, 0.001f)
    }

    @Test
    fun `wide screen share covers the complete sixteen by nine scene`() {
        val store = empty(SceneAspect.HORIZONTAL)
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        assertEquals(LayerPlacement.RESPONSIVE_SCREEN, layer.placement)
        assertEquals(0f, layer.x, 0.001f)
        assertEquals(0f, layer.y, 0.001f)
        assertEquals(1f, layer.w, 0.001f)
        assertEquals(1f, layer.h, 0.001f)
        assertEquals(LayerFit.STRETCH, layer.fit)

        store.adoptDisplayShape(scene.id, layer.id, displayAspect)
        val live = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, live.w, 0.001f)
        assertEquals(1f, live.h, 0.001f)
        assertEquals(LayerFit.STRETCH, live.fit)
        assertEquals(displayAspect, requireNotNull(live.mediaAspect), 0.001f)
    }

    @Test
    fun `responsive screen source follows scene aspect toggles`() {
        val store = empty(SceneAspect.HORIZONTAL)
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))

        store.setAspect(scene.id, SceneAspect.VERTICAL)
        var current = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, current.w, 0.001f)
        assertEquals(1f / 3f, current.h, 0.001f)
        assertEquals(1f / 3f, current.y, 0.001f)
        assertEquals(BackgroundMode.BLUR, store.active.background.mode)

        store.setAspect(scene.id, SceneAspect.HORIZONTAL)
        current = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, current.w, 0.001f)
        assertEquals(1f, current.h, 0.001f)
        assertEquals(0f, current.y, 0.001f)
    }

    @Test
    fun `a user moved source keeps its own box when capture dimensions arrive`() {
        val store = empty()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        store.resizeLayer(scene.id, layer.id, 0.1f, 0.1f, 0.5f, 0.2f)
        store.adoptDisplayShape(scene.id, layer.id, displayAspect)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(0.1f, after.x, 0.001f)
        assertEquals(0.1f, after.y, 0.001f)
        assertEquals(0.5f, after.w, 0.001f)
        assertEquals(0.2f, after.h, 0.001f)
        assertEquals(displayAspect, requireNotNull(after.mediaAspect), 0.001f)
    }

    @Test
    fun `a locked source is not changed by a capture callback`() {
        val store = empty()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        store.setLocked(scene.id, layer.id, true)
        val before = requireNotNull(store.active.layer(layer.id))
        store.adoptDisplayShape(scene.id, layer.id, displayAspect)
        assertEquals(before, requireNotNull(store.active.layer(layer.id)))
    }

    @Test
    fun `a second screen source remains an independently placed band`() {
        val store = empty()
        val scene = store.active
        val first = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        val second = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        store.adoptDisplayShape(scene.id, first.id, displayAspect)
        val primary = requireNotNull(store.active.layer(first.id))
        val other = requireNotNull(store.active.layer(second.id))
        assertEquals(LayerPlacement.RESPONSIVE_SCREEN, primary.placement)
        assertEquals(LayerPlacement.IN_BAND, other.placement)
        assertTrue("secondary layer remains smaller than the full scene", other.h < 1f)
    }

    @Test
    fun `screen layers default to stretch while other sources keep their fit default`() {
        val store = empty()
        val scene = store.active
        for (kind in SceneSourceKind.entries) {
            val layer = requireNotNull(store.addLayer(scene.id, kind))
            val expected = if (kind == SceneSourceKind.SCREEN) LayerFit.STRETCH else LayerFit.defaultFor(kind)
            assertEquals("${kind.name} default fit", expected, layer.fit)
        }
    }

    @Test
    fun `fill frame remains an explicit one tap override in portrait`() {
        val store = empty()
        val scene = store.active
        val layer = requireNotNull(store.addLayer(scene.id, SceneSourceKind.SCREEN))
        store.fillFrame(scene.id, layer.id)
        val after = requireNotNull(store.active.layer(layer.id))
        assertEquals(1f, after.w, 0.001f)
        assertEquals(1f, after.h, 0.001f)
        assertEquals(LayerFit.FILL, after.fit)
        assertEquals(LayerPlacement.STAGE, after.placement)
    }
    @Test fun `stretch selection preserves the complete existing landscape box`() {
        val store = empty(SceneAspect.HORIZONTAL)
        val layer = requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
        store.setMediaAspect(store.active.id, layer.id, 2400f / 1080f)
        store.setFit(store.active.id, layer.id, LayerFit.STRETCH)
        val result = requireNotNull(store.active.layer(layer.id))
        assertEquals(0f, result.x, .001f)
        assertEquals(0f, result.y, .001f)
        assertEquals(1f, result.w, .001f)
        assertEquals(1f, result.h, .001f)
    }

    @Test fun `shared stretch action changes only sampling in existing scenes`() {
        val store = empty()
        val id = store.active.id
        val screen = requireNotNull(store.addLayer(id, SceneSourceKind.SCREEN))
        store.setLayerPosition(id, screen.id, .1f, .2f)
        store.setLayerSize(id, screen.id, .8f, .4f)
        store.setFit(id, screen.id, LayerFit.FILL)
        val before = requireNotNull(store.active.layer(screen.id))
        store.stretchScreenLayers()
        assertEquals(before.copy(fit = LayerFit.STRETCH), store.active.layer(screen.id))
    }
    @Test fun `wide game capture retains all four edges in both default layouts`() {
        for (aspect in SceneAspect.entries) {
            val store = empty(aspect)
            requireNotNull(store.addLayer(store.active.id, SceneSourceKind.SCREEN))
            val plan = SceneRenderPlan.of(store.active, aspect.width, aspect.height) { 2400f / 1080f }
            val rendered = plan.layers.single()
            assertEquals(SourceCrop.WHOLE, rendered.crop)
            val rect = FitMath.place(rendered.width, rendered.height, rendered.contentAspect, rendered.layer.fit)
            assertEquals(0f, rect.left, .001f)
            assertEquals(0f, rect.top, .001f)
            assertEquals(rendered.width, rect.width, .001f)
            assertEquals(rendered.height, rect.height, .001f)
        }
    }
}
