package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.scene.*
import com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog

@Composable
fun ArcstreamSceneLibrary(state: StudioUiState, actions: StudioActions) {
    var rename by remember { mutableStateOf<Pair<String, String>?>(null) }
    var panel by remember { mutableStateOf<String?>(null) }
    val selectedCollection = state.sceneCollections.firstOrNull { it.id == state.activeCollectionId }
    Text("Collection: ${selectedCollection?.name ?: "All scenes"} · ${selectedCollection?.sceneIds?.size ?: state.scenes.size} scenes", color = ArcstreamDesign.text)
    ArcstreamActionGroup {
        ArcstreamAction("Collections", onClick = { panel = "collections" })
        ArcstreamAction("Reusable sources", onClick = { panel = "sources" })
        ArcstreamAction("Scene transitions", onClick = { panel = "transitions" })
    }
    if(panel != null) ArcstreamDialog(when(panel) { "collections" -> "Collections"; "sources" -> "Reusable sources"; else -> "Scene transitions" }, { panel = null }) {
        ArcstreamAction("Close library", onClick = { panel = null })
        if(panel == "collections") {
    ArcstreamCard {
        Text("Collections", color = ArcstreamDesign.text)
        ArcstreamAction("All scenes", onClick = { actions.onSelectCollection(ALL_SCENES_COLLECTION_ID) })
        ArcstreamAction("Create collection", onClick = actions.onCreateCollection)
        state.sceneCollections.forEach { c ->
            ArcstreamAction((if(c.id == state.activeCollectionId) "✓ " else "") + c.name, onClick = { actions.onSelectCollection(c.id) })
            ArcstreamAction("Rename ${c.name}", onClick = { rename = c.id to c.name; panel = null })
            ArcstreamAction("Delete ${c.name}", onClick = { actions.onDeleteCollection(c.id) })
        }
        val active = state.sceneCollections.firstOrNull { it.id == state.activeCollectionId }
        if(active != null) state.scenes.forEach { scene ->
            val member = scene.id in active.sceneIds
            ArcstreamAction((if(member) "Remove " else "Add ") + scene.name + (if(member) " from collection" else " to collection"), onClick = {
                if(member) actions.onRemoveSceneFromActiveCollection(scene.id) else actions.onAddSceneToActiveCollection(scene.id)
            })
        }
    }
        }
        if(panel == "sources") ArcstreamSourceLibrary(state, actions, false)
        if(panel == "transitions") ArcstreamTransitionControls(state, actions)
    }
    rename?.let { (id, name) -> RenameDialog("Rename collection", name, { rename = null }, { actions.onRenameCollection(id, it); rename = null }) }
}

@Composable
fun ArcstreamSourceLibrary(state: StudioUiState, actions: StudioActions, placing: Boolean) {
    var rename by remember { mutableStateOf<Pair<String, String>?>(null) }
    ArcstreamCard {
        Text("Reusable sources", color = ArcstreamDesign.text)
        Text("${state.sceneSources.size} / $MAX_STORED_SOURCES sources. Editing a shared source changes every linked placement unless it has a local override.", color = ArcstreamDesign.muted)
        SceneLayerKind.entries.forEach { kind -> ArcstreamAction("Create ${kind.name} source", enabled = state.sceneSources.size < MAX_STORED_SOURCES, onClick = { actions.onCreateSource(kind) }) }
        state.sceneSources.forEach { source ->
            val references = SceneSourceRegistry.placementRefCount(state.scenes, source.id)
            Text(source.name + " · " + source.kind.name + " · $references placements", color = ArcstreamDesign.text)
            ArcstreamAction("Rename ${source.name}", onClick = { rename = source.id to source.name })
            if(source.kind == SceneLayerKind.TEXT) ArcstreamField("Source text", source.text, { actions.onUpdateSourceText(source.id, it.take(MAX_TEXT_LAYER_CHARS)) }, singleLine = false)
            if(source.kind == SceneLayerKind.IMAGE || source.kind == SceneLayerKind.VIDEO) ArcstreamAction("Replace source media", onClick = { actions.onReplaceSourceMedia(source.id) })
            if(placing) ArcstreamAction("Place ${source.name} in this scene", onClick = { actions.onPlaceSource(source.id) })
            if(references > 0) Text("Remove or unlink its placements before deleting this shared source.", color = ArcstreamDesign.muted)
            ArcstreamAction("Delete source ${source.name}", enabled = references == 0, onClick = { actions.onDeleteSource(source.id) })
        }
    }
    rename?.let { (id, name) -> RenameDialog("Rename source", name, { rename = null }, { actions.onRenameSource(id, it); rename = null }) }
}

@Composable
fun ArcstreamTransitionControls(state: StudioUiState, actions: StudioActions) {
    val t = state.sceneTransition
    ArcstreamCard {
        Text("Scene transition", color = ArcstreamDesign.text)
        SceneTransitionType.entries.forEach { type -> ArcstreamAction((if(t.type == type) "✓ " else "") + type.name, onClick = { actions.onSceneTransition(t.copy(type = type)) }) }
        if(t.type == SceneTransitionType.CUT) Text("Cut switches instantly — nothing to preview.", color = ArcstreamDesign.muted)
        else {
        ArcstreamRange("Duration (ms)", t.durationMs.toFloat(), 200f..2000f) { actions.onSceneTransition(t.copy(durationMs = it.toInt())) }
        SceneAnimEasing.entries.forEach { easing -> ArcstreamAction((if(t.easing == easing) "✓ " else "") + easing.name, onClick = { actions.onSceneTransition(t.copy(easing = easing)) }) }
        ArcstreamTransitionDemo(t)
        }
    }
}

@Composable
fun ArcstreamSceneStyles(state: StudioUiState, actions: StudioActions, scene: StreamScene) {
    var rename by remember { mutableStateOf<Pair<String, String>?>(null) }
    ArcstreamCard {
        Text("Scene style presets (content only)", color = ArcstreamDesign.text)
        state.sceneThemes.forEach { theme ->
            ArcstreamAction("Apply ${theme.name}", onClick = { actions.onApplyTheme(scene.id, theme.id) })
            ArcstreamAction("Rename ${theme.name}", onClick = { rename = theme.id to theme.name })
            ArcstreamAction("Delete style ${theme.name}", onClick = { actions.onDeleteTheme(theme.id) })
        }
        scene.layers.forEach { layer -> ArcstreamAction("Capture style from ${layer.text.ifBlank { layer.kind.name }}", onClick = { actions.onCaptureTheme(scene.id, layer.id) }) }
    }
    rename?.let { (id, name) -> RenameDialog("Rename scene style", name, { rename = null }, { actions.onRenameTheme(id, it); rename = null }) }
}

@Composable
fun ArcstreamLayerAdvanced(state: StudioUiState, actions: StudioActions, scene: StreamScene, layer: StreamSceneLayer) {
    var open by remember { mutableStateOf(false) }
    ArcstreamAction(if(open) "Hide advanced layer controls" else "Advanced layer controls", onClick = { open = !open })
    if(!open) return
    if(layer.locked) { Text("Unlock this layer to edit its properties.", color = ArcstreamDesign.muted); return }
    if(layer.kind == SceneLayerKind.IMAGE) ArcstreamAction("Replace image", onClick = { actions.onReplaceImageLayer(scene.id, layer.id) })
    if(layer.kind == SceneLayerKind.VIDEO) ArcstreamAction("Replace video", onClick = { actions.onReplaceVideoLayer(scene.id, layer.id) })
    ArcstreamAction("Move one step forward", onClick = { actions.onMoveLayer(scene.id, layer.id, true) })
    ArcstreamAction("Move one step backward", onClick = { actions.onMoveLayer(scene.id, layer.id, false) })
    scene.layers.indices.forEach { index -> ArcstreamAction("Move to stack position ${index+1}", onClick = { actions.onMoveLayerToIndex(scene.id, layer.id, index) }) }
    SceneOverlayAnchor.entries.forEach { anchor -> ArcstreamAction((if(layer.anchor == anchor) "✓ " else "") + anchor.name, onClick = { actions.onLayerAnchor(scene.id, layer.id, anchor) }) }
    SceneScaleMode.entries.forEach { mode -> ArcstreamAction((if(layer.scaleMode == mode) "✓ " else "") + mode.name, onClick = { actions.onLayerScaleMode(scene.id, layer.id, mode) }) }
    ArcstreamColorField("Text ARGB", layer.textColor) { actions.onLayerTextColor(scene.id, layer.id, it) }
    ArcstreamColorField("Background ARGB", layer.backgroundColor ?: 0) { actions.onLayerBackground(scene.id, layer.id, it) }
    ArcstreamAction("Clear background", onClick = { actions.onLayerBackground(scene.id, layer.id, null) })
    ArcstreamColorField("Border ARGB", layer.borderColor) { actions.onLayerBorderColor(scene.id, layer.id, it) }
    ArcstreamColorField("Shadow ARGB", layer.shadowColor) { actions.onLayerShadowColor(scene.id, layer.id, it) }
    val source = state.sceneSources.firstOrNull { it.id == layer.sourceId }
    Text("Source: ${source?.name ?: "standalone"} · ${SceneSourceRegistry.placementRefCount(state.scenes, layer.sourceId)} placements", color = ArcstreamDesign.text)
    Text(if(layer.overrideText != null || layer.overrideUri != null) "This placement has local overrides; Clear restores inherited content." else "This placement inherits shared source content.", color = ArcstreamDesign.muted)
    state.sceneSources.filter { it.kind == layer.kind }.forEach { source -> ArcstreamAction("Link to ${source.name}", onClick = { actions.onLinkLayerToSource(scene.id, layer.id, source.id) }) }
    ArcstreamAction("Unlink source", enabled = layer.sourceId.isNotBlank(), onClick = { actions.onUnlinkLayer(scene.id, layer.id) })
    ArcstreamAction("Clear placement overrides", enabled = layer.sourceId.isNotBlank(), onClick = { actions.onClearLayerOverride(scene.id, layer.id) })
    val a = layer.animation ?: SceneLayerAnimation(SceneAnimPreset.FADE_IN, 500, 0, SceneAnimRepeat.ONCE, SceneAnimEasing.EASE_IN_OUT)
    SceneAnimPreset.entries.forEach { preset -> ArcstreamAction((if((layer.animation?.preset ?: SceneAnimPreset.NONE) == preset) "✓ " else "") + preset.name, onClick = { actions.onLayerAnimation(scene.id, layer.id, SceneLayerAnimation.of(preset, a.durationMs, a.delayMs, a.repeat, a.easing)) }) }
    if(layer.animation != null) {
        ArcstreamRange("Animation duration (ms)", a.durationMs.toFloat(), 100f..10000f) { actions.onLayerAnimation(scene.id, layer.id, a.copy(durationMs = it.toInt())) }
        ArcstreamRange("Animation delay (ms)", a.delayMs.toFloat(), 0f..10000f) { actions.onLayerAnimation(scene.id, layer.id, a.copy(delayMs = it.toInt())) }
        SceneAnimRepeat.entries.forEach { repeat -> ArcstreamAction(repeat.name, onClick = { actions.onLayerAnimation(scene.id, layer.id, a.copy(repeat = repeat)) }) }
        SceneAnimEasing.entries.forEach { easing -> ArcstreamAction(easing.name, onClick = { actions.onLayerAnimation(scene.id, layer.id, a.copy(easing = easing)) }) }
    }
}

@Composable
fun ArcstreamColorField(label: String, value: Int, onSave: (Int) -> Unit) {
    var draft by remember(value) { mutableStateOf("%08X".format(value)) }
    val parsed = draft.removePrefix("#").takeIf { it.length == 8 }?.toLongOrNull(16)?.toInt()
    ArcstreamField(label + " (8 hex digits)", draft, { draft = it })
    ArcstreamAction("Apply $label", enabled = parsed != null, onClick = { parsed?.let(onSave) })
}
