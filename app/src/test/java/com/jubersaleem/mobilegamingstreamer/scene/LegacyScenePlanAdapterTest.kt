package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyScenePlanAdapterTest {
    @Test fun restingTextAndImageQuadsSurviveNormalizedRoundTripAcrossOrientation() {
        for ((width, height) in listOf(1920 to 1080, 1080 to 1920)) {
            for (kind in listOf(NormalizedSceneKind.TEXT, NormalizedSceneKind.IMAGE)) {
                for (rotation in listOf(-170f, -45f, 0f, 30f, 90f, 180f)) {
                    val quad = FloatArray(8)
                    SceneTransformResolve.frameCornersPx(
                        SceneDrawFrame(430f, 320f, 160f, 50f, rotation), quad)
                    val converted = requireNotNull(LegacyScenePlanAdapter.fromRestingQuad(
                        "layer", kind, quad, width, height, locked = true))
                    val resolved = NormalizedScenePlan.resolve(width, height, listOf(converted)).layers.single()
                    assertArrayEquals(quad, resolved.pixelQuad(), 0.001f)
                    val oldNdc = FloatArray(8)
                    SceneTransformResolve.cornersToNdc(quad, width, height, oldNdc)
                    assertArrayEquals(oldNdc, resolved.ndcQuad(width, height), 0.00001f)
                    assertTrue(converted.locked)
                }
            }
        }
    }

    @Test fun positionAndPlateAspectScaleWithOutputResolution() {
        val quad = floatArrayOf(100f, 400f, 700f, 400f, 100f, 200f, 700f, 200f)
        val converted = requireNotNull(LegacyScenePlanAdapter.fromRestingQuad(
            "text", NormalizedSceneKind.TEXT, quad, 1920, 1080))
        val result = NormalizedScenePlan.resolve(3840, 2160, listOf(converted)).layers.single()
        assertArrayEquals(quad.map { it * 2 }.toFloatArray(), result.pixelQuad(), 0.001f)
    }

    @Test fun cannotSilentlyConvertShearReflectionOrCaptureAsOverlay() {
        val rectangle = floatArrayOf(0f, 100f, 200f, 100f, 0f, 0f, 200f, 0f)
        assertNull(LegacyScenePlanAdapter.fromRestingQuad("screen", NormalizedSceneKind.SCREEN,
            rectangle, 1920, 1080))
        assertNull(LegacyScenePlanAdapter.fromRestingQuad("image", NormalizedSceneKind.IMAGE,
            floatArrayOf(0f, 100f, 200f, 100f, 30f, 0f, 230f, 0f), 1920, 1080))
        assertNull(LegacyScenePlanAdapter.fromRestingQuad("image", NormalizedSceneKind.IMAGE,
            floatArrayOf(200f, 100f, 0f, 100f, 200f, 0f, 0f, 0f), 1920, 1080))
        assertNull(LegacyScenePlanAdapter.fromRestingQuad("image", NormalizedSceneKind.IMAGE,
            FloatArray(8), 1920, 1080))
        assertNull(LegacyScenePlanAdapter.fromRestingQuad("image", NormalizedSceneKind.IMAGE,
            FloatArray(3), 1920, 1080))
    }
}
