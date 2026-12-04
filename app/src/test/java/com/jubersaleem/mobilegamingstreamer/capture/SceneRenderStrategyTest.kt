package com.jubersaleem.mobilegamingstreamer.capture
import com.arcstream.studio.ui.model.*
import org.junit.Assert.*
import org.junit.Test
class SceneRenderStrategyTest {
    private val screen = SceneLayer("screen", "Screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f)
    private fun mode(layer: SceneLayer = screen) = SceneRenderStrategy.mode(SceneState("s", "S", sources=listOf(layer)), false)
    @Test fun exactOpaqueStretchScreenBypassesEvenOccludedExpensiveBackground() {
        assertEquals(SceneRenderStrategy.Mode.DIRECT_SCREEN, mode())
        assertEquals(SceneRenderStrategy.Mode.DIRECT_SCREEN, SceneRenderStrategy.mode(SceneState("s", "S",
            sources=listOf(screen), background=SceneBackground(mode=BackgroundMode.BLUR)), false))
    }
    @Test fun geometryFitRotationAndVisibilityCannotBeSilentlyChanged() {
        for (layer in listOf(screen.copy(w=.9999f), screen.copy(x=.0001f), screen.copy(rotation=1f),
            screen.copy(fit=LayerFit.FIT), screen.copy(fit=LayerFit.FILL), screen.copy(visible=false)))
            assertNotEquals(SceneRenderStrategy.Mode.DIRECT_SCREEN, mode(layer))
    }
    @Test fun overlayAndTransitionAlwaysRetainComposition() {
        val scene = SceneState("s", "S", sources=listOf(screen))
        assertEquals(SceneRenderStrategy.Mode.COMPLEX, SceneRenderStrategy.mode(scene, true))
        assertNotEquals(SceneRenderStrategy.Mode.DIRECT_SCREEN, SceneRenderStrategy.mode(scene.copy(sources=listOf(screen,
            screen.copy(id="text", kind=SceneSourceKind.TEXT))), false))
    }
    @Test fun hiddenOverlayDoesNotForceFullCompositionAndDynamicContentRemainsDynamic() {
        val scene = SceneState("s", "S", sources=listOf(screen, screen.copy(id="hidden", kind=SceneSourceKind.TEXT, visible=false)))
        assertEquals(SceneRenderStrategy.Mode.DIRECT_SCREEN, SceneRenderStrategy.mode(scene, false))
        assertEquals(SceneRenderStrategy.Mode.DYNAMIC_LAYERS, mode(screen.copy(kind=SceneSourceKind.VIDEO)))
    }
}
