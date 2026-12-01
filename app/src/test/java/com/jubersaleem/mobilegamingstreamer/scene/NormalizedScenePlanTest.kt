package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizedScenePlanTest {
    private fun layer(id: String = "screen", kind: NormalizedSceneKind = NormalizedSceneKind.SCREEN,
        aspect: Double = 16.0 / 9.0) = NormalizedSceneLayer(id, kind, SceneFractionBox.FULL, aspect)

    @Test fun landscapeScreenFitsInsidePortraitWithoutStretching() {
        val result = NormalizedScenePlan.resolve(1080, 1920, listOf(layer())).layers.single()
        assertEquals(1080.0, result.box.width, 0.0001)
        assertEquals(607.5, result.box.height, 0.0001)
        assertEquals(656.25, result.box.top, 0.0001)
        assertEquals(SceneSourceWindow(), result.crop)
    }

    @Test fun fillCropsContentWithoutChangingTheDestinationBox() {
        val result = NormalizedScenePlan.resolve(1080, 1920,
            listOf(layer().copy(fit = NormalizedSceneFit.FILL))).layers.single()
        assertEquals(1920.0, result.box.height, 0.0001)
        assertEquals(0.0, result.crop.top, 0.0001)
        assertEquals((9.0 / 16.0) / (16.0 / 9.0), result.crop.width, 0.0001)
        assertEquals((1.0 - result.crop.width) / 2.0, result.crop.left, 0.0001)
    }

    @Test fun explicitCropIsAppliedBeforeFit() {
        val result = NormalizedScenePlan.resolve(1000, 1000,
            listOf(layer(aspect = 2.0).copy(crop = SceneSourceWindow(0.25, 0.0, 0.75, 1.0)))).layers.single()
        assertEquals(1000.0, result.box.height, 0.0001)
        assertEquals(1000.0, result.box.width, 0.0001)
    }

    @Test fun resolutionScalingPreservesCompositionAndListOrder() {
        val inputs = listOf(layer(), layer("text", NormalizedSceneKind.TEXT, 3.0).copy(locked = true),
            layer("hidden", NormalizedSceneKind.IMAGE).copy(visible = false))
        val a = NormalizedScenePlan.resolve(1080, 1920, inputs)
        val b = NormalizedScenePlan.resolve(2160, 3840, inputs)
        assertEquals(listOf("screen", "text"), a.layers.map { it.id })
        a.layers.zip(b.layers).forEach { (small, large) ->
            assertEquals(small.box.left * 2, large.box.left, 0.0001)
            assertEquals(small.box.height * 2, large.box.height, 0.0001)
            assertArrayEquals(small.ndcQuad(a.width, a.height), large.ndcQuad(b.width, b.height), 0.0001f)
        }
    }

    @Test fun bitmapQuadUsesExistingTriangleStripOrderAndClockwiseRotation() {
        val image = layer("image", NormalizedSceneKind.IMAGE, 1.0)
        val result = NormalizedScenePlan.resolve(100, 100, listOf(image)).layers.single()
        assertArrayEquals(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), result.ndcQuad(100, 100), 0.0001f)
        val rotated = NormalizedScenePlan.resolve(100, 100,
            listOf(image.copy(rotationDegrees = 90.0))).layers.single()
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 100f, 100f, 0f, 100f, 100f), rotated.pixelQuad(), 0.0001f)
    }

    @Test fun pointerDeltaDoesNotApplyZoomTwice() {
        assertEquals(0.1f to 0.2f, normalizedSceneDelta(10f, 40f, 100f, 200f))
        assertEquals(0f to 0f, normalizedSceneDelta(Float.NaN, 1f, 100f, 200f))
        assertEquals(0f to 0f, normalizedSceneDelta(1f, 1f, 0f, 200f))
    }

    @Test fun nonFiniteGeometryRejected() { assertTrue(runCatching { SceneFractionBox(Double.NaN, 0.0, 1.0, 1.0) }.exceptionOrNull() is IllegalArgumentException) }

    @Test fun invertedCropRejected() { assertTrue(runCatching { SceneSourceWindow(0.8, 0.0, 0.2, 1.0) }.exceptionOrNull() is IllegalArgumentException) }

    @Test fun duplicateIdsRejected() { assertTrue(runCatching { NormalizedScenePlan.resolve(100, 100, listOf(layer(), layer())) }.exceptionOrNull() is IllegalArgumentException) }
}
