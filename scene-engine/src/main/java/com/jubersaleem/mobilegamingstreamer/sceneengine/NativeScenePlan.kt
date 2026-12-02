package com.jubersaleem.mobilegamingstreamer.sceneengine

import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.SceneRenderPlan
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.contentAspectFor
import com.arcstream.studio.ui.model.croppedAspect

/** Keep crop/fit authority inside the Scene module for native OES and reference Canvas renderers. */
fun nativeScenePlan(scene: SceneState, width: Int, height: Int, screenAspect: Float): SceneRenderPlan =
    SceneRenderPlan.of(scene, width, height) { layer ->
        val source = if (layer.kind == SceneSourceKind.SCREEN) screenAspect else BroadcastSceneHolder.sourceAspect(layer)
        source?.let { layer.contentAspectFor(it) } ?: layer.croppedAspect
    }
