package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import com.jubersaleem.mobilegamingstreamer.studio.layers.ArcstreamLayerReorderHandle
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.scene.*
import com.jubersaleem.mobilegamingstreamer.studio.canvas.*
import com.jubersaleem.mobilegamingstreamer.studio.components.*
import com.jubersaleem.mobilegamingstreamer.studio.inspector.*
import kotlin.math.roundToInt

/** New editor presentation; the backup is a behavior reference, never a UI dependency. */
@Composable
fun ArcstreamEditorWorkspace(state: StudioUiState, actions: StudioActions, scene: StreamScene, editor: SceneEditorState) {
    var panel by remember(scene.id) { mutableStateOf<String?>(null) }
    var inspected by remember(scene.id) { mutableStateOf<String?>(null) }
    var renaming by remember(scene.id) { mutableStateOf(false) }
    var frames by remember(scene.id) { mutableStateOf<Map<String, ArcstreamLayerFrame>>(emptyMap()) }
    val display = SceneSourceRegistry.resolveScene(scene, state.sceneSources)
    val selected = scene.layers.firstOrNull { it.id == editor.selectedLayerId(scene.id) }
    val layer = scene.layers.firstOrNull { it.id == inspected }
    fun inspect(id: String?) { editor.selectLayer(scene.id, id); inspected = id }
    Box(Modifier.fillMaxSize()) {
    ArcstreamPage(scene.name, { actions.onEditScene(null) }) {
        SceneErrorBanner(state.sceneError, actions.onDismissSceneError)
        Text("Saved locally · ${if(scene.id == state.activeSceneId) "Active scene" else "Not the active scene"}", color = ArcstreamDesign.text)
        SceneLiveApply.pillLabel(state.liveApplyStatus)?.let { Text("Live delivery: $it", color = ArcstreamDesign.text) }
        Text("Edits are staged. Push the active scene explicitly to update a running broadcast.", color = ArcstreamDesign.muted)
        ArcstreamActionGroup {
            ArcstreamAction("Rename scene", onClick = { renaming = true })
            ArcstreamAction("Set active", enabled = scene.id != state.activeSceneId, onClick = { actions.onActiveScene(scene.id) })
            ArcstreamAction(if(state.pushLiveInFlight) "Pushing scene…" else "Push scene live", enabled = SceneLiveApply.canPush(state.liveApplyStatus, state.pushLiveInFlight), onClick = { actions.onPushLive(scene.id) })
            ArcstreamAction("Delete scene", onClick = { actions.onDeleteScene(scene.id) })
        }
        Text("Canvas orientation: ${scene.orientation.name}", color = ArcstreamDesign.text)
        ArcstreamActionGroup { SceneDesignOrientation.entries.forEach { orientation -> ArcstreamAction(orientation.name, onClick = { actions.onSceneOrientation(scene.id, orientation) }) } }
        ArcstreamActionGroup {
            ArcstreamAction("Layers (${scene.layers.size})", onClick = { panel = "layers" })
            ArcstreamAction("Add source", onClick = { panel = "sources" })
            ArcstreamAction("Scene styles", onClick = { panel = "styles" })
            ArcstreamAction("Transitions", onClick = { panel = "transitions" })
        }
        ArcstreamSceneOverlayPreview(display, state.streamQuality.sessionWallStart,
            selectedId = selected?.id,
            onTransform = { id, transform -> actions.onUpdateLayerTransform(scene.id, id, transform) },
            onFrames = { if(frames != it) frames = it }, onSelect = ::inspect)
        Text("Selected: ${selected?.let { it.text.ifBlank { it.kind.name } } ?: "None — tap a layer or open Layers"}", color = ArcstreamDesign.text)
        if(selected != null) ArcstreamActionGroup {
            ArcstreamAction("Inspect selected layer", onClick = { inspected = selected.id })
            ArcstreamAction("Duplicate selected", onClick = { actions.onDuplicateLayer(scene.id, selected.id) })
            ArcstreamAction(if(selected.locked) "Unlock selected" else "Lock selected", onClick = { actions.onToggleLayerLock(scene.id, selected.id) })
            ArcstreamAction(if(selected.enabled) "Hide selected" else "Show selected", onClick = { actions.onToggleLayer(scene.id, selected.id) })
            ArcstreamAction("Delete selected", onClick = { editor.selectLayer(scene.id, null); actions.onRemoveLayer(scene.id, selected.id) })
            ArcstreamAction("Clear selection", onClick = { editor.selectLayer(scene.id, null) })
        }
    }
    if(renaming) RenameDialog("Rename scene", scene.name, { renaming = false }, { actions.onRenameScene(scene.id, it); renaming = false })
    panel?.let { current -> ArcstreamDialog(when(current) { "layers" -> "Layer manager"; "sources" -> "Source library"; "styles" -> "Scene styles"; else -> "Scene transitions" }, { panel = null }) {
        ArcstreamAction("Close panel", onClick = { panel = null })
        when(current) {
            "layers" -> {
                ArcstreamActionGroup {
                    ArcstreamAction("Add text", onClick = { actions.onAddLayer(scene.id) })
                    ArcstreamAction("Add image", onClick = { actions.onAddImageLayer(scene.id) })
                    ArcstreamAction("Add video", onClick = { actions.onAddVideoLayer(scene.id) })
                    ArcstreamAction("Add clock", onClick = { actions.onAddClockLayer(scene.id) })
                    ArcstreamAction("Add timer", onClick = { actions.onAddTimerLayer(scene.id) })
                    ArcstreamAction("Add viewers", onClick = { actions.onAddViewersLayer(scene.id) })
                    ArcstreamAction("Add status", onClick = { actions.onAddStatusLayer(scene.id) })
                }
                Text("Frontmost layer first. Drag its handle or use order controls in the inspector.", color = ArcstreamDesign.muted)
                scene.layers.asReversed().forEachIndexed { index, item -> key(item.id) {
                    var rowHeight by remember { mutableStateOf(0) }
                    ArcstreamCard(Modifier.onSizeChanged { rowHeight = it.height }) {
                    ArcstreamLayerReorderHandle(item.id, index, rowHeight, scene.layers.size, item.locked) { target -> actions.onMoveLayerToIndex(scene.id, item.id, target) }
                    Text("${item.zOrder}: ${item.text.ifBlank { item.kind.name }} · ${if(item.enabled) "visible" else "hidden"} · ${if(item.locked) "locked" else "unlocked"}", color = ArcstreamDesign.text)
                    ArcstreamActionGroup {
                        ArcstreamAction("Inspect ${item.id}", onClick = { panel = null; inspect(item.id) })
                        ArcstreamAction("Select ${item.id}", onClick = { editor.selectLayer(scene.id, item.id); panel = null })
                        ArcstreamAction(if(item.locked) "Unlock" else "Lock", onClick = { actions.onToggleLayerLock(scene.id, item.id) })
                        ArcstreamAction(if(item.enabled) "Hide" else "Show", onClick = { actions.onToggleLayer(scene.id, item.id) })
                        ArcstreamAction("Duplicate", onClick = { actions.onDuplicateLayer(scene.id, item.id) })
                        ArcstreamAction("Front", enabled = !item.locked, onClick = { actions.onMoveLayerToEdge(scene.id, item.id, true) })
                        ArcstreamAction("Back", enabled = !item.locked, onClick = { actions.onMoveLayerToEdge(scene.id, item.id, false) })
                        ArcstreamAction("Delete layer", onClick = { actions.onRemoveLayer(scene.id, item.id) })
                    }
                } } }
            }
            "sources" -> ArcstreamSourceLibrary(state, actions, true)
            "styles" -> ArcstreamSceneStyles(state, actions, scene)
            else -> ArcstreamTransitionControls(state, actions)
        }
    } }
    if(layer != null) {
    BackHandler { inspected = null }
    ArcstreamPage("Layer inspector · ${layer.kind.name}", { inspected = null }) {
        ArcstreamAction("Close inspector", onClick = { inspected = null })
        Text(if(layer.locked) "Locked: unlock before editing" else "Editing this scene placement", color = ArcstreamDesign.text)
        ArcstreamAction(if(layer.locked) "Unlock layer" else "Lock layer", onClick = { actions.onToggleLayerLock(scene.id, layer.id) })
        if(layer.kind == SceneLayerKind.TEXT && !layer.locked) ArcstreamField("Overlay text", display.layers.firstOrNull { it.id == layer.id }?.text ?: layer.text,
            { actions.onLayerText(scene.id, layer.id, it.take(MAX_TEXT_LAYER_CHARS)) }, singleLine = false)
        if(layer.kind == SceneLayerKind.IMAGE || layer.kind == SceneLayerKind.VIDEO) {
            ArcstreamMediaDetails(display.layers.firstOrNull { it.id == layer.id }?.imageUri, layer.kind == SceneLayerKind.VIDEO)
            if(layer.kind == SceneLayerKind.VIDEO) Text(if(state.videoPaused) "Video playback paused by the running session" else "Video motion plays in the live stream; editor shows a poster", color = ArcstreamDesign.muted)
        }
        ArcstreamNumericGeometry(scene.id, layer, frames[layer.id], actions)
        ArcstreamDisclosure("Transform sliders") { ArcstreamLayerTransformControls(scene.id, layer, actions) }
        ArcstreamDisclosure("Spacing, opacity, border & shadow") { ArcstreamLayerStyleControls(scene.id, layer, actions) }
        ArcstreamLayerAdvanced(state, actions, scene, layer)
        ArcstreamAction("Save this layer style as a preset", onClick = { actions.onCaptureTheme(scene.id, layer.id) })
        ArcstreamAction("Delete inspected layer", onClick = { inspected = null; editor.selectLayer(scene.id, null); actions.onRemoveLayer(scene.id, layer.id) })
    }
    }
    }
}

@Composable
fun ArcstreamNumericGeometry(sceneId: String, layer: StreamSceneLayer, frame: ArcstreamLayerFrame?, actions: StudioActions) {
    if(frame == null) { Text("Geometry unavailable until this layer can be measured.", color = ArcstreamDesign.muted); return }
    val rect = SceneRectPx(frame.left, frame.top, frame.right, frame.bottom)
    val quad = FloatArray(8); SceneInspector.homeQuad(rect, layer.transform, quad)
    val dimensions = SceneInspector.homeSizePx(quad)
    var x by remember(layer.id, frame, layer.transform) { mutableStateOf(SceneTransformResolve.quadCenterX(quad).roundToInt().toString()) }
    var y by remember(layer.id, frame, layer.transform) { mutableStateOf(SceneTransformResolve.quadCenterY(quad).roundToInt().toString()) }
    var width by remember(layer.id, frame, layer.transform) { mutableStateOf(dimensions.first.roundToInt().toString()) }
    var height by remember(layer.id, frame, layer.transform) { mutableStateOf(dimensions.second.roundToInt().toString()) }
    val cx = x.toFloatOrNull()?.takeIf { it.isFinite() }; val cy = y.toFloatOrNull()?.takeIf { it.isFinite() }
    val w = width.toIntOrNull()?.takeIf { it > 0 }; val h = height.toIntOrNull()?.takeIf { it > 0 }
    Text("Geometry · ${frame.canvasWidth} × ${frame.canvasHeight} reference canvas · aspect locked", color = ArcstreamDesign.text)
    if(!layer.locked) {
        ArcstreamField("X (center px)", x, { x = it }); ArcstreamField("Y (center px)", y, { y = it })
        ArcstreamField("Width (px)", width, { width = it }); ArcstreamField("Height (px)", height, { height = it })
    }
    ArcstreamAction("Apply geometry", enabled = !layer.locked && cx != null && cy != null && w != null && h != null, onClick = {
        if(cx != null && cy != null && w != null && h != null) actions.onUpdateLayerTransform(sceneId, layer.id, SceneInspector.transformForFrame(rect, layer.transform, cx, cy, w, h))
    })
    ArcstreamActionGroup {
        ArcstreamAction("FIT", enabled = !layer.locked, onClick = { actions.onUpdateLayerTransform(sceneId, layer.id, SceneCanvasFrame.transformForFit(rect, layer.transform, frame.canvasWidth, frame.canvasHeight)) })
        ArcstreamAction("FILL", enabled = !layer.locked, onClick = { actions.onUpdateLayerTransform(sceneId, layer.id, SceneCanvasFrame.transformForFill(rect, layer.transform, frame.canvasWidth, frame.canvasHeight)) })
        ArcstreamAction("FULL", enabled = !layer.locked, onClick = { actions.onUpdateLayerTransform(sceneId, layer.id, SceneCanvasFrame.transformForFullCanvas(rect, layer.transform, frame.canvasWidth, frame.canvasHeight)) })
        ArcstreamAction("Reset geometry", enabled = !layer.locked, onClick = { actions.onUpdateLayerTransform(sceneId, layer.id, SceneLayerTransform.IDENTITY) })
    }
}
