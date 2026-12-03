package com.jubersaleem.mobilegamingstreamer.capture

import com.arcstream.studio.ui.model.*

/** Eligibility is deliberately exact: no geometry epsilon that can erase an edge.
 * Transitions always retain whole-scene composition. Source OES alpha is opaque.
 */
internal object SceneRenderStrategy {
    enum class Mode { DIRECT_SCREEN, STATIC_LAYERS, DYNAMIC_LAYERS, COMPLEX }
    fun mode(scene: SceneState, transitioning: Boolean): Mode {
        if (transitioning) return Mode.COMPLEX
        val visible = scene.sources.filter { it.visible }
        val layer = visible.singleOrNull()
        if (layer != null && layer.kind == SceneSourceKind.SCREEN &&
            layer.x == 0f && layer.y == 0f && layer.w == 1f && layer.h == 1f &&
            layer.rotation == 0f && layer.framing == SourceFraming.WHOLE && layer.fit == LayerFit.STRETCH)
            return Mode.DIRECT_SCREEN
        if (scene.background.mode == BackgroundMode.BLUR) return Mode.COMPLEX
        return if (visible.any { it.kind in dynamic }) Mode.DYNAMIC_LAYERS else Mode.STATIC_LAYERS
    }
    private val dynamic = setOf(SceneSourceKind.CAMERA, SceneSourceKind.VIDEO,
        SceneSourceKind.IMAGE, SceneSourceKind.CHAT, SceneSourceKind.ALERT, SceneSourceKind.TIMER)
}
