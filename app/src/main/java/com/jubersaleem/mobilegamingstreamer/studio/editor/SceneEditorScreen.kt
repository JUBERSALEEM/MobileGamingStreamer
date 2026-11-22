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
import com.jubersaleem.mobilegamingstreamer.scene.LayerManagerPolicy
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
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
import com.jubersaleem.mobilegamingstreamer.studio.layers.LayerManagerSheet
import com.jubersaleem.mobilegamingstreamer.studio.live.LiveTransitionSection
import com.jubersaleem.mobilegamingstreamer.studio.sources.SourcePickerSheet

/**
 * R3 Scene Editor: top bar, orientation selector directly above
 * the large central canvas, bottom toolbar, then the interim
 * carried panels (inspector, sources, transition) that R7–R9
 * replace with dedicated sheets and flows; layers moved to the
 * R6 Layer Manager sheet. Canvas-first, selection from the single
 * [SceneEditorState] source of truth.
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
    val selectedLayerId = editorState.selectedLayerId(scene.id)
    var managerOpen by remember(scene.id) { mutableStateOf(false) }
    var pickerOpen by remember(scene.id) { mutableStateOf(false) }
    var renameOpen by remember(scene.id) { mutableStateOf(false) }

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
                onSelectLayer = { id -> editorState.selectLayer(scene.id, id) }
            )
        }
        SceneEditorToolbar(
            onOpenLayers = { managerOpen = true },
            onOpenSources = { pickerOpen = true },
            selectedLayerName = selectedLayer?.let { LayerManagerPolicy.layerTitle(it) },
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
        if (managerOpen) {
            LayerManagerSheet(
                scene = displayScene,
                selectedLayerId = effectiveSelection,
                onSelectLayer = { id -> editorState.selectLayer(scene.id, id) },
                onAddLayer = actions.onAddLayer,
                onAddImageLayer = actions.onAddImageLayer,
                onAddVideoLayer = actions.onAddVideoLayer,
                onAddClockLayer = actions.onAddClockLayer,
                onAddTimerLayer = actions.onAddTimerLayer,
                onRemoveLayer = actions.onRemoveLayer,
                onMoveLayer = actions.onMoveLayer,
                onMoveLayerToIndex = actions.onMoveLayerToIndex,
                onMoveLayerToEdge = actions.onMoveLayerToEdge,
                onDuplicateLayer = actions.onDuplicateLayer,
                onToggleLayerLock = actions.onToggleLayerLock,
                onToggleLayer = actions.onToggleLayer,
                onDismiss = { managerOpen = false }
            )
        }
        if (pickerOpen) {
            SourcePickerSheet(
                scenes = allScenes,
                sources = sceneSources,
                targetSceneName = scene.name,
                targetLayerCount = scene.layers.size,
                onCreateSource = actions.onCreateSource,
                onRenameSource = actions.onRenameSource,
                onUpdateSourceText = actions.onUpdateSourceText,
                onReplaceSourceMedia = actions.onReplaceSourceMedia,
                onDeleteSource = actions.onDeleteSource,
                onPlaceSource = actions.onPlaceSource,
                onDismiss = { pickerOpen = false }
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
