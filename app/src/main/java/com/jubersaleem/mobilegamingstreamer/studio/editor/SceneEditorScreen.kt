package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.StudioActions
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.studio.canvas.SceneCanvasOrientationSelector
import com.jubersaleem.mobilegamingstreamer.studio.canvas.ScenePreviewCanvas
import com.jubersaleem.mobilegamingstreamer.studio.canvas.rememberMeasuredSceneInputs
import com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog
import com.jubersaleem.mobilegamingstreamer.studio.components.SceneErrorBanner
import com.jubersaleem.mobilegamingstreamer.studio.inspector.LayerInspectorPanel
import com.jubersaleem.mobilegamingstreamer.studio.layers.LayerListPanel
import com.jubersaleem.mobilegamingstreamer.studio.live.LiveTransitionSection
import com.jubersaleem.mobilegamingstreamer.studio.sources.SourcesPanel

/**
 * R3 Scene Editor: top bar, orientation selector directly above
 * the large central canvas, bottom toolbar, then the interim
 * carried panels (inspector, layers, sources, transition) that
 * R6–R9 replace with dedicated sheets and flows. Canvas-first,
 * selection from the single [SceneEditorState] source of truth.
 *
 * [scene] is the RAW scene (edit callbacks target real layer ids);
 * [displayScene] is the K2-baked view used for titles, canvas, and
 * panels, exactly like the old card.
 */
@Composable
fun SceneEditorScreen(
    scene: StreamScene,
    allScenes: List<StreamScene>,
    sceneSources: List<StreamSceneSource>,
    isActive: Boolean,
    sceneTransition: SceneTransition,
    onSceneTransition: (SceneTransition) -> Unit,
    streamOrientation: String,
    broadcastActive: Boolean,
    videoPaused: Boolean,
    sceneError: String?,
    onDismissSceneError: () -> Unit,
    editorState: SceneEditorState,
    actions: StudioActions
) {
    val displayScene = remember(scene, sceneSources) {
        SceneSourceRegistry.resolveScene(scene, sceneSources)
    }
    val measuredInputs = rememberMeasuredSceneInputs(displayScene)
    val specById = remember(measuredInputs) {
        measuredInputs.entries.associate { it.first.id to it.first }
    }
    val sourceRefCounts = remember(allScenes, sceneSources) {
        sceneSources.associate { it.id to SceneSourceRegistry.placementRefCount(allScenes, it.id) }
    }
    val selectedLayerId = editorState.selectedLayerId(scene.id)
    var expandedLayers by remember(scene.id) { mutableStateOf(setOf<String>()) }
    var layersVisible by remember(scene.id) { mutableStateOf(true) }
    var sourcesVisible by remember(scene.id) { mutableStateOf(false) }
    var renameOpen by remember(scene.id) { mutableStateOf(false) }
    fun layerKey(sceneId: String, layerId: String) = "$sceneId/$layerId"

    val effectiveSelection =
        SceneInspector.resolveSelection(displayScene.layers.map { it.id }, selectedLayerId)
    val selectedLayer = displayScene.layers.firstOrNull { it.id == effectiveSelection }

    Column(
        modifier = Modifier.testTag("scene_editor"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SceneEditorTopBar(
            sceneName = scene.name,
            isActive = isActive,
            onBack = { actions.onEditScene(null) },
            onSetActive = { actions.onActiveScene(scene.id) },
            onRename = { renameOpen = true },
            onDelete = { actions.onDeleteScene(scene.id) }
        )
        SceneCanvasOrientationSelector(
            selected = scene.orientation,
            onSelect = { actions.onSceneOrientation(scene.id, it) }
        )
        Box(modifier = Modifier.testTag("scene_canvas")) {
            ScenePreviewCanvas(
                scene = displayScene,
                streamOrientation = streamOrientation,
                onUpdateLayerTransform = actions.onUpdateLayerTransform,
                selectedLayerId = selectedLayerId,
                onSelectLayer = { id ->
                    editorState.selectLayer(scene.id, id)
                    // Interim additive expand (K4 behavior preserved
                    // until R6 replaces rows with the Layer Manager).
                    if (id != null) {
                        val key = layerKey(scene.id, id)
                        if (!expandedLayers.contains(key)) expandedLayers = expandedLayers + key
                    }
                }
            )
        }
        SceneEditorToolbar(
            layersVisible = layersVisible,
            sourcesVisible = sourcesVisible,
            onToggleLayers = { layersVisible = !layersVisible },
            onToggleSources = { sourcesVisible = !sourcesVisible },
            selectedLayerName = selectedLayer?.let { layerNameFor(it.kind, it.text) },
            selectedLocked = selectedLayer?.locked == true,
            selectedVisible = selectedLayer?.enabled != false,
            onDuplicateSelected = {
                if (effectiveSelection != null) {
                    actions.onDuplicateLayer(scene.id, effectiveSelection)
                }
            },
            onToggleSelectedLock = {
                if (effectiveSelection != null) {
                    actions.onToggleLayerLock(scene.id, effectiveSelection)
                }
            },
            onToggleSelectedVisibility = {
                if (effectiveSelection != null) {
                    actions.onToggleLayer(scene.id, effectiveSelection)
                }
            },
            onDeleteSelected = {
                if (effectiveSelection != null) {
                    editorState.selectLayer(scene.id, null)
                    actions.onRemoveLayer(scene.id, effectiveSelection)
                }
            },
            onClearSelection = { editorState.selectLayer(scene.id, null) }
        )
        SceneErrorBanner(sceneError = sceneError, onDismiss = onDismissSceneError)
        // Interim inspector context (moved here from inside the
        // canvas; R8 makes it a sheet). Clears safely when the
        // selected layer is gone.
        val inspectedLayer = selectedLayer
        val inspectedSpec = specById[effectiveSelection]
        val inspectedMeasured =
            measuredInputs.entries.firstOrNull { it.first.id == effectiveSelection }?.second
        if (inspectedLayer != null && inspectedSpec != null && inspectedMeasured != null) {
            val srcId = inspectedLayer.sourceId
            LayerInspectorPanel(
                sceneId = scene.id,
                layer = inspectedLayer,
                spec = inspectedSpec,
                measuredPx = inspectedMeasured,
                refWidthPx = measuredInputs.refWidthPx,
                refHeightPx = measuredInputs.refHeightPx,
                orientationLabel = if (scene.orientation == SceneDesignOrientation.PORTRAIT) "PORTRAIT"
                else "LANDSCAPE",
                sourceName = if (srcId.isBlank()) null
                else sceneSources.firstOrNull { it.id == srcId }?.name ?: "(missing)",
                onUpdateLayerTransform = actions.onUpdateLayerTransform
            )
        }
        if (layersVisible) {
            LayerListPanel(
                scene = displayScene,
                sources = sceneSources,
                sourceRefCounts = sourceRefCounts,
                onLinkLayerToSource = actions.onLinkLayerToSource,
                onUnlinkLayer = actions.onUnlinkLayer,
                onClearLayerOverride = actions.onClearLayerOverride,
                expandedLayers = expandedLayers,
                onToggleExpand = { key ->
                    expandedLayers = if (expandedLayers.contains(key)) {
                        expandedLayers - key
                    } else {
                        expandedLayers + key
                    }
                },
                layerKey = ::layerKey,
                onAddLayer = actions.onAddLayer,
                onAddImageLayer = actions.onAddImageLayer,
                onAddVideoLayer = actions.onAddVideoLayer,
                onAddClockLayer = actions.onAddClockLayer,
                onAddTimerLayer = actions.onAddTimerLayer,
                onRemoveLayer = actions.onRemoveLayer,
                onReplaceImageLayer = actions.onReplaceImageLayer,
                sceneLive = broadcastActive && isActive,
                videoPaused = videoPaused,
                onReplaceVideoLayer = actions.onReplaceVideoLayer,
                onMoveLayer = actions.onMoveLayer,
                onDuplicateLayer = actions.onDuplicateLayer,
                onToggleLayerLock = actions.onToggleLayerLock,
                onMoveLayerToEdge = actions.onMoveLayerToEdge,
                onToggleLayer = actions.onToggleLayer,
                onLayerText = actions.onLayerText,
                onLayerAnchor = actions.onLayerAnchor,
                onLayerMargin = actions.onLayerMargin,
                onLayerMaxWidth = actions.onLayerMaxWidth,
                onLayerAlpha = actions.onLayerAlpha,
                onLayerScaleMode = actions.onLayerScaleMode,
                onLayerAnimation = actions.onLayerAnimation,
                onLayerTextColor = actions.onLayerTextColor,
                onLayerBackground = actions.onLayerBackground,
                onLayerBorderWidth = actions.onLayerBorderWidth,
                onLayerBorderColor = actions.onLayerBorderColor,
                onLayerCornerRadius = actions.onLayerCornerRadius,
                onLayerShadowOffset = actions.onLayerShadowOffset,
                onLayerShadowColor = actions.onLayerShadowColor
            )
        }
        if (sourcesVisible) {
            SourcesPanel(
                scenes = allScenes,
                sources = sceneSources,
                targetSceneName = scene.name,
                onCreateSource = actions.onCreateSource,
                onRenameSource = actions.onRenameSource,
                onUpdateSourceText = actions.onUpdateSourceText,
                onReplaceSourceMedia = actions.onReplaceSourceMedia,
                onDeleteSource = actions.onDeleteSource,
                onPlaceSource = actions.onPlaceSource
            )
        }
        LiveTransitionSection(
            transition = sceneTransition,
            demoScene = displayScene,
            onChange = onSceneTransition
        )
        if (renameOpen) {
            RenameDialog(
                title = "Rename scene",
                currentName = scene.name,
                onDismiss = { renameOpen = false },
                onConfirm = {
                    actions.onRenameScene(scene.id, it)
                    renameOpen = false
                }
            )
        }
    }
}

private fun layerNameFor(kind: SceneLayerKind, text: String): String = when (kind) {
    SceneLayerKind.IMAGE -> "Image layer"
    SceneLayerKind.VIDEO -> "Video layer"
    SceneLayerKind.CLOCK -> "Clock widget"
    SceneLayerKind.TIMER -> "Stream timer"
    SceneLayerKind.TEXT -> if (text.isBlank()) "(empty text)" else text
}
