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
import com.jubersaleem.mobilegamingstreamer.scene.LiveApplyStatus
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneTheme
import com.jubersaleem.mobilegamingstreamer.studio.canvas.SceneCanvasOrientationSelector
import com.jubersaleem.mobilegamingstreamer.studio.canvas.ScenePreviewCanvas
import com.jubersaleem.mobilegamingstreamer.studio.canvas.rememberMeasuredSceneInputs
import com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog
import com.jubersaleem.mobilegamingstreamer.studio.components.SceneErrorBanner
import com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy
import com.jubersaleem.mobilegamingstreamer.studio.inspector.LayerInspectorSheet
import com.jubersaleem.mobilegamingstreamer.studio.layers.LayerManagerSheet
import com.jubersaleem.mobilegamingstreamer.studio.live.LiveTransitionSection
import com.jubersaleem.mobilegamingstreamer.studio.sources.SourcePickerSheet
import com.jubersaleem.mobilegamingstreamer.studio.themes.ThemePickerSheet

/**
 * R3 Scene Editor: top bar, orientation selector directly above
 * the large central canvas, bottom toolbar, then the interim
 * carried transition panel (R9 replaces it); layers, sources,
 * and the layer inspector are R6/R7/R8 bottom sheets now.
 * Canvas-first, selection from the single [SceneEditorState]
 * source of truth.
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
    sceneThemes: List<StreamSceneTheme> = emptyList(),
    liveApplyStatus: LiveApplyStatus = LiveApplyStatus.NOT_LIVE,
    pushLiveInFlight: Boolean = false,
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
    var themesOpen by remember(scene.id) { mutableStateOf(false) }
    var inspectorLayerId by remember(scene.id) { mutableStateOf<String?>(null) }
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
            liveApplyStatus = liveApplyStatus,
            pushLiveInFlight = pushLiveInFlight,
            onBack = { actions.onEditScene(null) },
            onSetActive = { actions.onActiveScene(scene.id) },
            onRename = { renameOpen = true },
            onDelete = { actions.onDeleteScene(scene.id) },
            onPushLive = { actions.onPushLive(scene.id) }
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
                // R8 tap-opens-inspector: the gesture layer reports
                // taps only (drags never select), so this fires for
                // taps alone — never mid-drag.
                onSelectLayer = { id ->
                    editorState.selectLayer(scene.id, id)
                    if (id != null) inspectorLayerId = id
                }
            )
        }
        SceneEditorToolbar(
            onOpenLayers = { managerOpen = true },
            onOpenSources = { pickerOpen = true },
            onOpenThemes = { themesOpen = true },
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
            onClearSelection = { editorState.selectLayer(scene.id, null) },
            onUndo = { actions.onUndoScene(scene.id) },
            onRedo = { actions.onRedoScene(scene.id) },
            canUndo = actions.sceneCanUndo,
            canRedo = actions.sceneCanRedo
        )
        SceneErrorBanner(sceneError = sceneError, onDismiss = onDismissSceneError)
        // R8 unified inspector sheet (canvas tap or manager EDIT
        // opens it for the tapped layer). Closes safely when the
        // inspected layer is gone (delete resolves to null).
        val inspectedLayer = displayScene.layers.firstOrNull { it.id == inspectorLayerId }
        val inspectedSpec = specById[inspectorLayerId]
        val inspectedMeasured =
            measuredInputs.entries.firstOrNull { it.first.id == inspectorLayerId }?.second
        if (inspectedLayer != null && inspectedSpec != null && inspectedMeasured != null) {
            val srcId = inspectedLayer.sourceId
            LayerInspectorSheet(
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
                linkedSource = sceneSources.firstOrNull { it.id == srcId },
                sourceRefCount = SceneSourceRegistry.placementRefCount(allScenes, srcId),
                linkCandidates = InspectorPolicy.linkCandidates(
                    sceneSources, inspectedLayer.kind, srcId
                ),
                onLinkSource = actions.onLinkLayerToSource,
                onUnlinkSource = actions.onUnlinkLayer,
                onClearOverride = actions.onClearLayerOverride,
                onRemoveLayer = { sid, lid ->
                    editorState.selectLayer(sid, null)
                    inspectorLayerId = null
                    actions.onRemoveLayer(sid, lid)
                },
                onReplaceImageLayer = actions.onReplaceImageLayer,
                sceneLive = broadcastActive && isActive,
                videoPaused = videoPaused,
                onReplaceVideoLayer = actions.onReplaceVideoLayer,
                onUpdateLayerTransform = actions.onUpdateLayerTransform,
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
                onLayerShadowColor = actions.onLayerShadowColor,
                onCaptureTheme = actions.onCaptureTheme,
                onDismiss = { inspectorLayerId = null }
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
                onAddViewersLayer = actions.onAddViewersLayer,
                onAddStatusLayer = actions.onAddStatusLayer,
                onRemoveLayer = actions.onRemoveLayer,
                onMoveLayer = actions.onMoveLayer,
                onMoveLayerToIndex = actions.onMoveLayerToIndex,
                onMoveLayerToEdge = actions.onMoveLayerToEdge,
                onDuplicateLayer = actions.onDuplicateLayer,
                onToggleLayerLock = actions.onToggleLayerLock,
                onToggleLayer = actions.onToggleLayer,
                onInspectLayer = { inspectorLayerId = it },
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
        if (themesOpen) {
            ThemePickerSheet(
                themes = sceneThemes,
                onApplyTheme = { actions.onApplyTheme(scene.id, it) },
                onRenameTheme = actions.onRenameTheme,
                onDeleteTheme = actions.onDeleteTheme,
                onDismiss = { themesOpen = false }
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
