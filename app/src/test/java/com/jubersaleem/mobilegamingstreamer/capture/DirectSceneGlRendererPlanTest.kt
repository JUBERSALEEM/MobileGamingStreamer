package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source pins for the cached Direct scene plan path. The device GL surface is
 * not JVM-exercisable, so this file pins the wiring that keeps per-frame work
 * out of the render loop and keeps caches correct across scene changes.
 */
class DirectSceneGlRendererPlanTest {

    private fun src(): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneGlRenderer.kt"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneGlRenderer.kt")
        )
        return candidates.firstNotNullOfOrNull { if (it.isFile) it.readText() else null }
            ?: throw AssertionError("missing source: capture/DirectSceneGlRenderer.kt")
    }

    @Test
    fun perLayerGeometryIsResolvedOncePerPlanNotOncePerFrame() {
        val text = src()
        val plan = text.split("private fun plan(", limit = 2)[1].split("private class Locations", limit = 2)[0]
        assertTrue("plan must resolve per-layer geometry eagerly",
            plan.contains("PlannedLayerGeometry.of("))
        // The draw loop must consume the planned value, not re-derive it.
        val renderLoop = text.split("for (planned in cached.layers)", limit = 2)[1]
            .split("/** Non-capture backgrounds", limit = 2)[0]
        assertFalse(renderLoop.contains("FitMath.place("))
        assertFalse(renderLoop.contains("DirectSceneGeometry.clip("))
        assertFalse(renderLoop.contains("PlanLayer"))
    }

    @Test
    fun scissorIsSkippedOnlyWhenItIsANoOp() {
        val text = src()
        val helper = File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/PlannedLayerGeometry.kt")
            .takeIf { it.isFile }?.readText()
            ?: File("src/main/java/com/jubersaleem/mobilegamingstreamer/capture/PlannedLayerGeometry.kt").readText()
        // The skip flag is computed once in the helper and never re-derived per frame.
        assertTrue(helper.contains("skipScissor = rotation == 0f && bounds"))
        assertTrue(text.contains("if (!planned.skipScissor)"))
        // Scissor is disabled no later than the loop iteration that enabled it.
        assertTrue(text.contains("if (!planned.skipScissor) GL.glDisable(GL.GL_SCISSOR_TEST)"))
    }

    @Test
    fun backgroundCacheSkipsPerFrameKeyConstruction() {
        val text = src()
        assertFalse("background key must not be rebuilt every frame", text.contains("BackgroundKey"))
        // The cached comparison uses scalar fields directly.
        assertTrue(text.contains("it.background == plan.background && it.width == plan.width"))
        assertTrue(text.contains("it.image === image && it.generation == generation"))
    }

    @Test
    fun planCacheStillInvalidatesOnSceneSizeAspectAndAspects() {
        val text = src()
        val plan = text.split("private fun plan(", limit = 2)[1].split("private class Locations", limit = 2)[0]
        // The cache key is scene identity + dims + screen aspect + per-layer aspects.
        for (word in listOf("old.scene === scene", "old.width == width", "old.height == height",
                "old.screenAspect == aspect", "aspectsMatch(old, scene, aspect)")) {
            assertTrue("plan cache must invalidate on $word", plan.contains(word))
        }
        // The cached plan must be rebuilt when the scene/size changes — no stale-scene pin.
        assertTrue("plan cache must compare per-layer aspects",
            text.contains("aspectsMatch"))
    }

    @Test
    fun continuePathNeverReusesStalePlannedGeometry() {
        val text = src()
        // The render loop iterates the cached planned list built in plan().
        assertTrue(text.contains("for (planned in cached.layers)"))
        // And the draw path must not keep a per-output geometry cache alive across plans.
        assertTrue("releaseOutput must drop the cached plan", text.contains("plans.keys.filter { it == id || it.startsWith(\"\$id:\") }.forEach { plans.remove(it) }"))
    }
}
