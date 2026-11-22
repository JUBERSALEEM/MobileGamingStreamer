package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R6 manager core: display order, drag-reorder, steppers, vocabulary. */
class LayerManagerPolicyTest {
    private fun layer(id: String, z: Int, kind: SceneLayerKind = SceneLayerKind.TEXT) =
        StreamSceneLayer(
            id = id, text = id, anchor = SceneOverlayAnchor.CENTER,
            zOrder = z, marginPx = 0, maxWidthPx = 1920, alpha = 1f, kind = kind
        )

    @Test fun displayOrderIsFrontFirst() {
        val layers = listOf(layer("a", 1), layer("b", 3), layer("c", 2))
        assertEquals(listOf("b", "c", "a"), LayerManagerPolicy.displayOrder(layers).map { it.id })
        // z ties break by id (deterministic, matches draw order).
        val tied = listOf(layer("b", 1), layer("a", 1))
        assertEquals(listOf("b", "a"), LayerManagerPolicy.displayOrder(tied).map { it.id })
    }

    @Test fun dragReorderToFrontAndBack() {
        val layers = listOf(layer("a", 1), layer("b", 2), layer("c", 3), layer("d", 4))
        // Display 0 (front) -> list end.
        assertEquals(
            listOf("b", "c", "d", "a"),
            LayerManagerPolicy.moveLayerToIndex(layers, "a", 0).map { it.id }
        )
        // Display n-1 (back) -> list start.
        assertEquals(
            listOf("d", "a", "b", "c"),
            LayerManagerPolicy.moveLayerToIndex(layers, "d", 3).map { it.id }
        )
        // Middle landing: b to display 1.
        assertEquals(
            listOf("a", "c", "b", "d"),
            LayerManagerPolicy.moveLayerToIndex(layers, "b", 1).map { it.id }
        )
    }

    @Test fun dragReorderClampsAndIgnoresUnknown() {
        val layers = listOf(layer("a", 1), layer("b", 2))
        // "a" is already at display 1 (back): clamp-to-back is a no-op.
        assertEquals(
            listOf("a", "b"),
            LayerManagerPolicy.moveLayerToIndex(layers, "a", 99).map { it.id }
        )
        // Clamp-to-front moves it to the list end.
        assertEquals(
            listOf("b", "a"),
            LayerManagerPolicy.moveLayerToIndex(layers, "a", -99).map { it.id }
        )
        assertEquals(layers, LayerManagerPolicy.moveLayerToIndex(layers, "ghost", 0))
    }

    @Test fun stepperEnablement() {
        assertFalse(LayerManagerPolicy.canMoveTowardFront(0))
        assertTrue(LayerManagerPolicy.canMoveTowardFront(1))
        assertTrue(LayerManagerPolicy.canMoveTowardBack(0, 3))
        assertFalse(LayerManagerPolicy.canMoveTowardBack(2, 3))
        assertFalse(LayerManagerPolicy.canMoveTowardBack(0, 1))
    }

    @Test fun titlesFavorContentForTextAndKindOtherwise() {
        assertEquals("Hello", LayerManagerPolicy.layerTitle(layer("a", 1).copy(text = "Hello")))
        assertEquals("(empty text)", LayerManagerPolicy.layerTitle(layer("a", 1).copy(text = "  ")))
        assertEquals("Image layer", LayerManagerPolicy.layerTitle(layer("a", 1, SceneLayerKind.IMAGE)))
        assertEquals("Video layer", LayerManagerPolicy.layerTitle(layer("a", 1, SceneLayerKind.VIDEO)))
        assertEquals("Clock widget", LayerManagerPolicy.layerTitle(layer("a", 1, SceneLayerKind.CLOCK)))
        assertEquals("Stream timer", LayerManagerPolicy.layerTitle(layer("a", 1, SceneLayerKind.TIMER)))
    }

    @Test fun kindTagsCoverAllKinds() {
        assertEquals("TEXT", LayerManagerPolicy.kindTag(SceneLayerKind.TEXT))
        assertEquals("IMAGE", LayerManagerPolicy.kindTag(SceneLayerKind.IMAGE))
        assertEquals("VIDEO", LayerManagerPolicy.kindTag(SceneLayerKind.VIDEO))
        assertEquals("CLOCK", LayerManagerPolicy.kindTag(SceneLayerKind.CLOCK))
        assertEquals("TIMER", LayerManagerPolicy.kindTag(SceneLayerKind.TIMER))
    }

    @Test fun statusSuffixMatrix() {
        assertEquals("", LayerManagerPolicy.statusSuffix(layer("a", 1)))
        assertEquals(
            " • hidden",
            LayerManagerPolicy.statusSuffix(layer("a", 1).copy(enabled = false))
        )
        assertEquals(
            " • locked",
            LayerManagerPolicy.statusSuffix(layer("a", 1).copy(locked = true))
        )
        assertEquals(
            " • hidden • locked",
            LayerManagerPolicy.statusSuffix(layer("a", 1).copy(enabled = false, locked = true))
        )
    }

    @Test fun dragReorderSurvivesNormalizeAndStoreCodec() {
        // The full funnel: display-index reorder -> normalizedZ ->
        // store encode/decode keeps the new order with z 1..N.
        val scene = StreamScene(
            id = "s", name = "S",
            layers = listOf(layer("a", 1), layer("b", 2), layer("c", 3))
        )
        val moved = LayerManagerPolicy.moveLayerToIndex(scene.layers, "a", 0)
        val normalized = scene.copy(layers = moved).normalizedZ()
        assertEquals(listOf("b", "c", "a"), normalized.layers.map { it.id })
        assertEquals(listOf(1, 2, 3), normalized.layers.map { it.zOrder })
        val decoded = SceneConfigCodec.decodeStore(SceneConfigCodec.encodeStore(listOf(normalized)))
        assertEquals(1, decoded.size)
        assertEquals(listOf("b", "c", "a"), decoded.first().layers.map { it.id })
        assertEquals(listOf("b", "c", "a"), LayerManagerPolicy.displayOrder(decoded.first().layers).map { it.id }
            .asReversed())
    }
}
