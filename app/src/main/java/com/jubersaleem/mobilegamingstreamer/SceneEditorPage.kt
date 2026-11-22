package com.jubersaleem.mobilegamingstreamer

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STATIC_OVERLAY_LAYERS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_TEXT_LAYER_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_TRANSITION_DURATION_MS
import com.jubersaleem.mobilegamingstreamer.scene.MIN_TRANSITION_DURATION_MS
import com.jubersaleem.mobilegamingstreamer.scene.BORDER_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.SHADOW_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.TEXT_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimEasing
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimPreset
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimRepeat
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLayer
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvasProfile
import com.jubersaleem.mobilegamingstreamer.scene.SceneClockWidgets
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLoader
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.INSPECTOR_HANDLE_TOUCH_PX
import com.jubersaleem.mobilegamingstreamer.scene.SceneEditorViewport
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspectorHandle
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.ScenePickQuad
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBox
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransformResolve
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerStyle
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvas
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlaySpec
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayStack
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayLayerInput
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneVideoProbe
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBoxes
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransitionType
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransitions
import com.jubersaleem.mobilegamingstreamer.scene.SceneSizePx
import com.jubersaleem.mobilegamingstreamer.scene.SceneTextLayerLayout
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.SceneCollectionCodec
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** UI slider bounds (the pure codec/H4 validation backstop stays authoritative). */
internal const val SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX = 640
internal const val SCENE_BORDER_MAX_UI_PX = 64
internal const val SCENE_RADIUS_MAX_UI_PX = 64
internal const val SCENE_SHADOW_MAX_UI_PX = 32
internal const val SCENE_LAYER_MAX_MARGIN_UI_PX = 256
internal const val SCENE_LAYER_MIN_MAX_WIDTH_UI_PX = 320
internal const val SCENE_LAYER_MAX_MAX_WIDTH_UI_PX = 1920

private val textColorSwatches = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF5252.toInt(), 0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), 0xFF448AFF.toInt()
)

private val backgroundSwatches: List<Int?> = listOf(
    null, 0xCC000000.toInt(), 0xB3FFFFFF.toInt(), 0xCCFF5252.toInt(),
    0xCC448AFF.toInt(), 0xCC4CAF50.toInt()
)

private val borderColorSwatches = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF5252.toInt(), 0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), 0xFF448AFF.toInt()
)

private val shadowColorSwatches = listOf(
    0x99000000.toInt(), 0x66000000.toInt(), 0x66FFFFFF.toInt(), 0x99FF5252.toInt()
)

private val anchorLabels = mapOf(
    SceneOverlayAnchor.TOP_LEFT to "Top left",
    SceneOverlayAnchor.TOP_RIGHT to "Top right",
    SceneOverlayAnchor.BOTTOM_LEFT to "Bottom left",
    SceneOverlayAnchor.BOTTOM_RIGHT to "Bottom right",
    SceneOverlayAnchor.CENTER to "Center"
)

/**
 * H5 SCENES page: scene management (create/select/duplicate/delete/
 * rename) with an inline layer editor and a 16:9 composition preview.
 * Stateless layout: all state is activity-owned and pushed down; every
 * control maps to a real renderer capability (H4 stack).
 */
@Composable
fun SceneEditorPage(
    scenes: List<StreamScene>,
    activeSceneId: String?,
    editingSceneId: String?,
    sceneError: String?,
    onCreateScene: () -> Unit,
    onActiveScene: (String) -> Unit,
    onEditScene: (String?) -> Unit,
    onDuplicateScene: (String) -> Unit,
    onDeleteScene: (String) -> Unit,
    onRenameScene: (String, String) -> Unit,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    onSelectCollection: (String) -> Unit,
    onCreateCollection: () -> Unit,
    onDeleteCollection: (String) -> Unit,
    onRenameCollection: (String, String) -> Unit,
    onAddSceneToActiveCollection: (String) -> Unit,
    onRemoveSceneFromActiveCollection: (String) -> Unit,
    sceneSources: List<StreamSceneSource>,
    onCreateSource: (SceneLayerKind) -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit,
    onLinkLayerToSource: (String, String, String) -> Unit,
    onUnlinkLayer: (String, String) -> Unit,
    onClearLayerOverride: (String, String) -> Unit,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    sceneTransition: SceneTransition,
    onSceneTransition: (SceneTransition) -> Unit,
    onSceneOrientation: (String, SceneDesignOrientation) -> Unit,
    streamOrientation: String,
    broadcastActive: Boolean,
    videoPaused: Boolean,
    onAddLayer: (String) -> Unit,
    onAddImageLayer: (String) -> Unit,
    onAddVideoLayer: (String) -> Unit,
    onAddClockLayer: (String) -> Unit,
    onAddTimerLayer: (String) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onReplaceImageLayer: (String, String) -> Unit,
    onReplaceVideoLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onLayerText: (String, String, String) -> Unit,
    onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit,
    onLayerMargin: (String, String, Int) -> Unit,
    onLayerMaxWidth: (String, String, Int) -> Unit,
    onLayerAlpha: (String, String, Float) -> Unit,
    onLayerScaleMode: (String, String, SceneScaleMode) -> Unit,
    onLayerAnimation: (String, String, SceneLayerAnimation?) -> Unit,
    onLayerTextColor: (String, String, Int) -> Unit,
    onLayerBackground: (String, String, Int?) -> Unit,
    onLayerBorderWidth: (String, String, Int) -> Unit,
    onLayerBorderColor: (String, String, Int) -> Unit,
    onLayerCornerRadius: (String, String, Int) -> Unit,
    onLayerShadowOffset: (String, String, Int) -> Unit,
    onLayerShadowColor: (String, String, Int) -> Unit,
    onDismissSceneError: () -> Unit
) {
    val p = LocalMgsPalette.current
    var expandedLayers by remember { mutableStateOf(setOf<String>()) }
    fun layerKey(sceneId: String, layerId: String) = "$sceneId/$layerId"
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayPageHeader(
            eyebrow = "Scenes",
            title = "Scene editor",
            subtitle = "Text overlays for your live stream. The active scene is used on your next GO LIVE."
        )
        if (sceneError != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.warning.copy(alpha = 0.16f))
                    .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = sceneError,
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Dismiss message",
                    onClick = onDismissSceneError
                )
            }
        }
        val viewingCustomCollection = activeCollectionId != ALL_SCENES_COLLECTION_ID
        val visibleScenes = SceneCollectionCodec.scenesInCollection(
            activeCollectionId, scenes, sceneCollections
        )
        CollectionCard(
            scenes = scenes,
            sceneCollections = sceneCollections,
            activeCollectionId = activeCollectionId,
            onSelectCollection = onSelectCollection,
            onCreateCollection = onCreateCollection,
            onDeleteCollection = onDeleteCollection,
            onRenameCollection = onRenameCollection
        )
        val sourceRefCounts = remember(scenes, sceneSources) {
            sceneSources.associate { it.id to SceneSourceRegistry.placementRefCount(scenes, it.id) }
        }
        val sourceTargetName = remember(scenes, editingSceneId, activeSceneId) {
            scenes.firstOrNull { it.id == (editingSceneId ?: activeSceneId) }?.name ?: "scene"
        }
        SourcesCard(
            sources = sceneSources,
            refCounts = sourceRefCounts,
            targetSceneName = sourceTargetName,
            onCreateSource = onCreateSource,
            onRenameSource = onRenameSource,
            onUpdateSourceText = onUpdateSourceText,
            onReplaceSourceMedia = onReplaceSourceMedia,
            onDeleteSource = onDeleteSource,
            onPlaceSource = onPlaceSource
        )
        ClayButton(
            label = "CREATE NEW SCENE",
            onClick = onCreateScene,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Add
        )
        TransitionCard(
            transition = sceneTransition,
            demoScene = scenes.firstOrNull { it.id == (editingSceneId ?: activeSceneId) },
            onChange = onSceneTransition
        )
        if (viewingCustomCollection && visibleScenes.isEmpty()) {
            Text(
                text = "This collection is empty. Add scenes below — they stay in All Scenes too.",
                color = p.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        visibleScenes.forEach { scene ->
            SceneCard(
                scene = scene,
                isActive = scene.id == activeSceneId,
                isEditing = scene.id == editingSceneId,
                expandedLayers = expandedLayers,
                onToggleExpand = { key ->
                    expandedLayers = if (expandedLayers.contains(key)) {
                        expandedLayers - key
                    } else {
                        expandedLayers + key
                    }
                },
                layerKey = ::layerKey,
                onActiveScene = onActiveScene,
                onEditScene = onEditScene,
                onDuplicateScene = onDuplicateScene,
                onDeleteScene = onDeleteScene,
                onRenameScene = onRenameScene,
                onSceneOrientation = onSceneOrientation,
                streamOrientation = streamOrientation,
                broadcastActive = broadcastActive,
                videoPaused = videoPaused,
                onAddLayer = onAddLayer,
                onAddImageLayer = onAddImageLayer,
                onAddVideoLayer = onAddVideoLayer,
                onAddClockLayer = onAddClockLayer,
                onAddTimerLayer = onAddTimerLayer,
                onRemoveLayer = onRemoveLayer,
                onReplaceImageLayer = onReplaceImageLayer,
                onReplaceVideoLayer = onReplaceVideoLayer,
                onMoveLayer = onMoveLayer,
                onDuplicateLayer = onDuplicateLayer,
                onToggleLayerLock = onToggleLayerLock,
                onMoveLayerToEdge = onMoveLayerToEdge,
                onToggleLayer = onToggleLayer,
                onLayerText = onLayerText,
                onLayerAnchor = onLayerAnchor,
                onLayerMargin = onLayerMargin,
                onLayerMaxWidth = onLayerMaxWidth,
                onLayerAlpha = onLayerAlpha,
                onLayerScaleMode = onLayerScaleMode,
                onLayerAnimation = onLayerAnimation,
                onLayerTextColor = onLayerTextColor,
                onLayerBackground = onLayerBackground,
                onLayerBorderWidth = onLayerBorderWidth,
                onLayerBorderColor = onLayerBorderColor,
                onLayerCornerRadius = onLayerCornerRadius,
                onLayerShadowOffset = onLayerShadowOffset,
                onLayerShadowColor = onLayerShadowColor,
                showRemoveFromCollection = viewingCustomCollection,
                onRemoveFromCollection = onRemoveSceneFromActiveCollection,
                sources = sceneSources,
                sourceRefCounts = sourceRefCounts,
                onLinkLayerToSource = onLinkLayerToSource,
                onUnlinkLayer = onUnlinkLayer,
                onClearLayerOverride = onClearLayerOverride,
                onUpdateLayerTransform = onUpdateLayerTransform,
                // K4: selecting a layer on the canvas opens its
                // inspector (additive expand; never collapses rows).
                onSelectLayer = { id ->
                    if (id != null) {
                        val key = layerKey(scene.id, id)
                        if (!expandedLayers.contains(key)) expandedLayers = expandedLayers + key
                    }
                },
            )
        }
        if (viewingCustomCollection) {
            AddScenesCard(
                scenes = scenes,
                sceneCollections = sceneCollections,
                activeCollectionId = activeCollectionId,
                onAddScene = onAddSceneToActiveCollection
            )
        }
        Text(
            text = "Scenes apply the next time you go live. The preview is a local 1080p-reference layout, not the live stream.",
            color = p.muted,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun SourcesCard(
    sources: List<StreamSceneSource>,
    refCounts: Map<String, Int>,
    targetSceneName: String,
    onCreateSource: (SceneLayerKind) -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    var expandedSources by remember { mutableStateOf(setOf<String>()) }
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ClaySectionLabel("Sources")
            Text(
                text = "Reusable content: one source can sit in many scenes. Edits here update every scene using the source.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Text(
                text = "NEW SOURCE:",
                color = p.muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp
            )
            ClayButtonRow {
                ClayButton(
                    label = "TEXT",
                    onClick = { onCreateSource(SceneLayerKind.TEXT) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "IMAGE",
                    onClick = { onCreateSource(SceneLayerKind.IMAGE) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "VIDEO",
                    onClick = { onCreateSource(SceneLayerKind.VIDEO) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            ClayButtonRow {
                ClayButton(
                    label = "CLOCK",
                    onClick = { onCreateSource(SceneLayerKind.CLOCK) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "TIMER",
                    onClick = { onCreateSource(SceneLayerKind.TIMER) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            sources.forEach { source ->
                SourceRow(
                    source = source,
                    refCount = refCounts[source.id] ?: 0,
                    targetSceneName = targetSceneName,
                    expanded = expandedSources.contains(source.id),
                    onToggleExpand = {
                        expandedSources = if (expandedSources.contains(source.id)) {
                            expandedSources - source.id
                        } else {
                            expandedSources + source.id
                        }
                    },
                    onRenameSource = onRenameSource,
                    onUpdateSourceText = onUpdateSourceText,
                    onReplaceSourceMedia = onReplaceSourceMedia,
                    onDeleteSource = onDeleteSource,
                    onPlaceSource = onPlaceSource
                )
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: StreamSceneSource,
    refCount: Int,
    targetSceneName: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    val kindLabel = if (source.kind == SceneLayerKind.IMAGE) "Image"
    else if (source.kind == SceneLayerKind.VIDEO) "Video"
    else if (source.kind == SceneLayerKind.CLOCK) "Clock"
    else if (source.kind == SceneLayerKind.TIMER) "Timer"
    else "Text"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .then(clayInsetModifier(RoundedCornerShape(22.dp), rim = false))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "$kindLabel • used by $refCount placement" +
                        (if (refCount == 1) "" else "s") +
                        if (source.implicit) " • auto" else "",
                    color = p.muted,
                    fontSize = 10.sp
                )
            }
            ClayIconButton(
                icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse source" else "Expand source",
                onClick = onToggleExpand
            )
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete " + source.name,
                onClick = { onDeleteSource(source.id) }
            )
        }
        if (expanded) {
            ClayTextField(
                value = source.name,
                onValueChange = { onRenameSource(source.id, it) },
                label = "Source name"
            )
            if (source.kind == SceneLayerKind.TEXT) {
                ClayTextField(
                    value = source.text,
                    onValueChange = { onUpdateSourceText(source.id, it) },
                    label = "Source text (updates every scene using it)"
                )
            } else if (source.kind == SceneLayerKind.IMAGE || source.kind == SceneLayerKind.VIDEO) {
                Text(
                    text = if (source.mediaUri == null) "No media attached."
                    else "Media attached.",
                    color = p.muted,
                    fontSize = 11.sp
                )
                ClayButton(
                    label = "REPLACE MEDIA",
                    onClick = { onReplaceSourceMedia(source.id) },
                    style = ClayButtonStyle.Raised
                )
            } else {
                Text(
                    text = "No content to edit — time is rendered live.",
                    color = p.muted,
                    fontSize = 11.sp
                )
            }
            ClayButton(
                label = "ADD TO SCENE",
                onClick = { onPlaceSource(source.id) },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add
            )
            Text(
                text = "Places into \"" + targetSceneName + "\" (the scene being edited).",
                color = p.muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun CollectionCard(
    scenes: List<StreamScene>,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    onSelectCollection: (String) -> Unit,
    onCreateCollection: () -> Unit,
    onDeleteCollection: (String) -> Unit,
    onRenameCollection: (String, String) -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ClaySectionLabel("Collections")
            Text(
                text = "Collections are saved views over your scenes — switching never changes the live scene.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            CollectionRow(
                name = "All Scenes",
                count = scenes.size,
                selected = activeCollectionId == ALL_SCENES_COLLECTION_ID,
                onSelect = { onSelectCollection(ALL_SCENES_COLLECTION_ID) },
                onDelete = null
            )
            sceneCollections.forEach { collection ->
                val count = collection.sceneIds.count { id -> scenes.any { it.id == id } }
                CollectionRow(
                    name = collection.name,
                    count = count,
                    selected = collection.id == activeCollectionId,
                    onSelect = { onSelectCollection(collection.id) },
                    onDelete = { onDeleteCollection(collection.id) }
                )
                if (collection.id == activeCollectionId) {
                    ClayTextField(
                        value = collection.name,
                        onValueChange = { onRenameCollection(collection.id, it) },
                        label = "Collection name"
                    )
                }
            }
            ClayButton(
                label = "NEW COLLECTION",
                onClick = onCreateCollection,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add
            )
        }
    }
}

@Composable
private fun CollectionRow(
    name: String,
    count: Int,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    ClayButtonRow {
        ClayButton(
            label = (if (selected) "✓ " else "") + name + " (" + count + ")",
            onClick = onSelect,
            modifier = Modifier.weight(1f),
            style = if (selected) ClayButtonStyle.Filled else ClayButtonStyle.Raised
        )
        if (onDelete != null) {
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete " + name,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun AddScenesCard(
    scenes: List<StreamScene>,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    onAddScene: (String) -> Unit
) {
    val collection = sceneCollections.firstOrNull { it.id == activeCollectionId } ?: return
    val candidates = scenes.filterNot { collection.sceneIds.contains(it.id) }
    if (candidates.isEmpty()) return
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ClaySectionLabel("Add to " + collection.name)
            Text(
                text = "Scenes stay in All Scenes too — collections only reference them.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            candidates.forEach { scene ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = scene.name,
                        color = p.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "ADD",
                        onClick = { onAddScene(scene.id) },
                        icon = Icons.Rounded.Add
                    )
                }
            }
        }
    }
}

@Composable
private fun SceneCard(
    scene: StreamScene,
    isActive: Boolean,
    isEditing: Boolean,
    expandedLayers: Set<String>,
    onToggleExpand: (String) -> Unit,
    layerKey: (String, String) -> String,
    onActiveScene: (String) -> Unit,
    onEditScene: (String?) -> Unit,
    onDuplicateScene: (String) -> Unit,
    onDeleteScene: (String) -> Unit,
    onRenameScene: (String, String) -> Unit,
    showRemoveFromCollection: Boolean,
    onRemoveFromCollection: (String) -> Unit,
    sources: List<StreamSceneSource>,
    sourceRefCounts: Map<String, Int>,
    onLinkLayerToSource: (String, String, String) -> Unit,
    onUnlinkLayer: (String, String) -> Unit,
    onClearLayerOverride: (String, String) -> Unit,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onSceneOrientation: (String, SceneDesignOrientation) -> Unit,
    streamOrientation: String,
    broadcastActive: Boolean,
    videoPaused: Boolean,
    onAddLayer: (String) -> Unit,
    onAddImageLayer: (String) -> Unit,
    onAddClockLayer: (String) -> Unit,
    onAddTimerLayer: (String) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onReplaceImageLayer: (String, String) -> Unit,
    onAddVideoLayer: (String) -> Unit,
    onReplaceVideoLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onLayerText: (String, String, String) -> Unit,
    onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit,
    onLayerMargin: (String, String, Int) -> Unit,
    onLayerMaxWidth: (String, String, Int) -> Unit,
    onLayerAlpha: (String, String, Float) -> Unit,
    onLayerScaleMode: (String, String, SceneScaleMode) -> Unit,
    onLayerAnimation: (String, String, SceneLayerAnimation?) -> Unit,
    onLayerTextColor: (String, String, Int) -> Unit,
    onLayerBackground: (String, String, Int?) -> Unit,
    onLayerBorderWidth: (String, String, Int) -> Unit,
    onLayerBorderColor: (String, String, Int) -> Unit,
    onLayerCornerRadius: (String, String, Int) -> Unit,
    onLayerShadowOffset: (String, String, Int) -> Unit,
    onLayerShadowColor: (String, String, Int) -> Unit,
) {
    val p = LocalMgsPalette.current
    val visibleCount = scene.layers.count { it.enabled }
    // K2: the card shows the BAKED scene (effective source content in
    // titles, thumbnails, and the preview); ids are preserved by
    // baking, so every edit callback still targets the real layer.
    val displayScene = remember(scene, sources) {
        SceneSourceRegistry.resolveScene(scene, sources)
    }
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ClaySectionLabel(if (isActive) "Active scene" else "Scene")
                    if (isEditing) {
                        ClayTextField(
                            value = scene.name,
                            onValueChange = { onRenameScene(scene.id, it) },
                            label = "Scene name"
                        )
                    } else {
                        Text(
                            text = scene.name,
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Text(
                        text = "${scene.layers.size} layers • $visibleCount visible • " +
                            if (scene.orientation == SceneDesignOrientation.PORTRAIT) "Portrait" else "Landscape",
                        color = p.muted,
                        fontSize = 11.sp
                    )
                }
                if (isActive) {
                    ClayStatusPill(label = "ACTIVE", tone = ClayTone.Live)
                }
            }
            if (isEditing) {
                ClayOptionGroup(
                    title = "Canvas",
                    options = listOf("Landscape", "Portrait"),
                    selected = if (scene.orientation == SceneDesignOrientation.PORTRAIT) "Portrait" else "Landscape",
                    onSelect = { label ->
                        onSceneOrientation(
                            scene.id,
                            if (label == "Portrait") SceneDesignOrientation.PORTRAIT
                            else SceneDesignOrientation.LANDSCAPE
                        )
                    }
                )
                ScenePreviewCanvas(
                    scene = displayScene,
                    streamOrientation = streamOrientation,
                    onUpdateLayerTransform = onUpdateLayerTransform,
                    sources = sources,
                    onSelectLayer = onSelectLayer
                )
                LayerListEditor(
                    scene = displayScene,
                    sources = sources,
                    sourceRefCounts = sourceRefCounts,
                    onLinkLayerToSource = onLinkLayerToSource,
                    onUnlinkLayer = onUnlinkLayer,
                    onClearLayerOverride = onClearLayerOverride,
                    expandedLayers = expandedLayers,
                    onToggleExpand = onToggleExpand,
                    layerKey = layerKey,
                    onAddLayer = onAddLayer,
                    onAddImageLayer = onAddImageLayer,
                    onAddVideoLayer = onAddVideoLayer,
                    onAddClockLayer = onAddClockLayer,
                    onAddTimerLayer = onAddTimerLayer,
                    onRemoveLayer = onRemoveLayer,
                    onReplaceImageLayer = onReplaceImageLayer,
                    sceneLive = broadcastActive && isActive,
                    videoPaused = videoPaused,
                    onReplaceVideoLayer = onReplaceVideoLayer,
                    onMoveLayer = onMoveLayer,
                    onDuplicateLayer = onDuplicateLayer,
                    onToggleLayerLock = onToggleLayerLock,
                    onMoveLayerToEdge = onMoveLayerToEdge,
                    onToggleLayer = onToggleLayer,
                    onLayerText = onLayerText,
                    onLayerAnchor = onLayerAnchor,
                    onLayerMargin = onLayerMargin,
                    onLayerMaxWidth = onLayerMaxWidth,
                    onLayerAlpha = onLayerAlpha,
                    onLayerScaleMode = onLayerScaleMode,
                    onLayerAnimation = onLayerAnimation,
                    onLayerTextColor = onLayerTextColor,
                    onLayerBackground = onLayerBackground,
                    onLayerBorderWidth = onLayerBorderWidth,
                    onLayerBorderColor = onLayerBorderColor,
                    onLayerCornerRadius = onLayerCornerRadius,
                    onLayerShadowOffset = onLayerShadowOffset,
                    onLayerShadowColor = onLayerShadowColor,
                )
            }
            ClayButtonRow {
                if (!isActive) {
                    ClayButton(
                        label = "USE",
                        onClick = { onActiveScene(scene.id) },
                        modifier = Modifier.weight(1f),
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Check
                    )
                }
                ClayButton(
                    label = if (isEditing) "DONE" else "EDIT",
                    onClick = { onEditScene(if (isEditing) null else scene.id) },
                    modifier = Modifier.weight(1f),
                    style = if (isEditing) ClayButtonStyle.Filled else ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Edit
                )
                ClayButton(
                    label = "COPY",
                    onClick = { onDuplicateScene(scene.id) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.ContentCopy
                )
                ClayButton(
                    label = "DELETE",
                    onClick = { onDeleteScene(scene.id) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Delete
                )
            }
            if (showRemoveFromCollection) {
                ClayButtonRow {
                    ClayButton(
                        label = "REMOVE FROM COLLECTION",
                        onClick = { onRemoveFromCollection(scene.id) },
                        modifier = Modifier.weight(1f),
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Close
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerListEditor(
    scene: StreamScene,
    sources: List<StreamSceneSource>,
    sourceRefCounts: Map<String, Int>,
    onLinkLayerToSource: (String, String, String) -> Unit,
    onUnlinkLayer: (String, String) -> Unit,
    onClearLayerOverride: (String, String) -> Unit,
    expandedLayers: Set<String>,
    onToggleExpand: (String) -> Unit,
    layerKey: (String, String) -> String,
    onAddLayer: (String) -> Unit,
    onAddImageLayer: (String) -> Unit,
    onAddVideoLayer: (String) -> Unit,
    onAddClockLayer: (String) -> Unit,
    onAddTimerLayer: (String) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onReplaceImageLayer: (String, String) -> Unit,
    sceneLive: Boolean,
    videoPaused: Boolean,
    onReplaceVideoLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onLayerText: (String, String, String) -> Unit,
    onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit,
    onLayerMargin: (String, String, Int) -> Unit,
    onLayerMaxWidth: (String, String, Int) -> Unit,
    onLayerAlpha: (String, String, Float) -> Unit,
    onLayerScaleMode: (String, String, SceneScaleMode) -> Unit,
    onLayerAnimation: (String, String, SceneLayerAnimation?) -> Unit,
    onLayerTextColor: (String, String, Int) -> Unit,
    onLayerBackground: (String, String, Int?) -> Unit,
    onLayerBorderWidth: (String, String, Int) -> Unit,
    onLayerBorderColor: (String, String, Int) -> Unit,
    onLayerCornerRadius: (String, String, Int) -> Unit,
    onLayerShadowOffset: (String, String, Int) -> Unit,
    onLayerShadowColor: (String, String, Int) -> Unit,
) {
    val p = LocalMgsPalette.current
    val atCap = scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS
    // Front-to-back display (top of the list draws last, like a layers
    // panel); each row carries its real z badge so the order is explicit.
    val frontFirst = scene.layersInDrawOrder().asReversed()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "LAYERS — TOP IS FRONT",
                color = p.muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClayButton(
                    label = "ADD TEXT",
                    onClick = { onAddLayer(scene.id) },
                    enabled = !atCap,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "ADD IMAGE",
                    onClick = { onAddImageLayer(scene.id) },
                    enabled = !atCap,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "ADD VIDEO",
                    onClick = { onAddVideoLayer(scene.id) },
                    enabled = !atCap,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClayButton(
                label = "ADD CLOCK",
                onClick = { onAddClockLayer(scene.id) },
                enabled = !atCap,
                style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Add
            )
            ClayButton(
                label = "ADD TIMER",
                onClick = { onAddTimerLayer(scene.id) },
                enabled = !atCap,
                style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Add
            )
        }
        if (atCap) {
            Text(
                text = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene). Remove a layer to add another.",
                color = p.muted,
                fontSize = 11.sp
            )
        }
        if (frontFirst.isEmpty()) {
            Text(
                text = "No layers yet. Add a text layer to start composing.",
                color = p.muted,
                fontSize = 11.sp
            )
        }
        frontFirst.forEachIndexed { displayIndex, layer ->
            val linkedSource = sources.firstOrNull { it.id == layer.sourceId }
            LayerRow(
                sceneId = scene.id,
                layer = layer,
                linkedSource = linkedSource,
                sourceRefCount = sourceRefCounts[layer.sourceId] ?: 0,
                linkCandidates = sources.filter { it.kind == layer.kind && it.id != layer.sourceId },
                onLinkSource = onLinkLayerToSource,
                onUnlinkSource = onUnlinkLayer,
                onClearOverride = onClearLayerOverride,
                expanded = expandedLayers.contains(layerKey(scene.id, layer.id)),
                onToggleExpand = { onToggleExpand(layerKey(scene.id, layer.id)) },
                canMoveFront = displayIndex > 0,
                canMoveBack = displayIndex < frontFirst.size - 1,
                onRemoveLayer = onRemoveLayer,
                onReplaceImageLayer = onReplaceImageLayer,
                sceneLive = sceneLive,
                videoPaused = videoPaused,
                onReplaceVideoLayer = onReplaceVideoLayer,
                onMoveLayer = onMoveLayer,
                onDuplicateLayer = onDuplicateLayer,
                onToggleLayerLock = onToggleLayerLock,
                onMoveLayerToEdge = onMoveLayerToEdge,
                onToggleLayer = onToggleLayer,
                onLayerText = onLayerText,
                onLayerAnchor = onLayerAnchor,
                onLayerMargin = onLayerMargin,
                onLayerMaxWidth = onLayerMaxWidth,
                onLayerAlpha = onLayerAlpha,
                onLayerScaleMode = onLayerScaleMode,
                onLayerAnimation = onLayerAnimation,
                onLayerTextColor = onLayerTextColor,
                onLayerBackground = onLayerBackground,
                onLayerBorderWidth = onLayerBorderWidth,
                onLayerBorderColor = onLayerBorderColor,
                onLayerCornerRadius = onLayerCornerRadius,
                onLayerShadowOffset = onLayerShadowOffset,
                onLayerShadowColor = onLayerShadowColor,
            )
        }
    }
}

@Composable
private fun LayerRow(
    sceneId: String,
    layer: StreamSceneLayer,
    linkedSource: StreamSceneSource?,
    sourceRefCount: Int,
    linkCandidates: List<StreamSceneSource>,
    onLinkSource: (String, String, String) -> Unit,
    onUnlinkSource: (String, String) -> Unit,
    onClearOverride: (String, String) -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    canMoveFront: Boolean,
    canMoveBack: Boolean,
    onRemoveLayer: (String, String) -> Unit,
    onReplaceImageLayer: (String, String) -> Unit,
    sceneLive: Boolean,
    videoPaused: Boolean,
    onReplaceVideoLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onLayerText: (String, String, String) -> Unit,
    onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit,
    onLayerMargin: (String, String, Int) -> Unit,
    onLayerMaxWidth: (String, String, Int) -> Unit,
    onLayerAlpha: (String, String, Float) -> Unit,
    onLayerScaleMode: (String, String, SceneScaleMode) -> Unit,
    onLayerAnimation: (String, String, SceneLayerAnimation?) -> Unit,
    onLayerTextColor: (String, String, Int) -> Unit,
    onLayerBackground: (String, String, Int?) -> Unit,
    onLayerBorderWidth: (String, String, Int) -> Unit,
    onLayerBorderColor: (String, String, Int) -> Unit,
    onLayerCornerRadius: (String, String, Int) -> Unit,
    onLayerShadowOffset: (String, String, Int) -> Unit,
    onLayerShadowColor: (String, String, Int) -> Unit,
) {
    val p = LocalMgsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .then(clayInsetModifier(RoundedCornerShape(22.dp), rim = false))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayIconButton(
                icon = if (layer.enabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = if (layer.enabled) "Hide layer" else "Show layer",
                onClick = { onToggleLayer(sceneId, layer.id) }
            )
            ClayIconButton(
                icon = if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = if (layer.locked) "Unlock layer" else "Lock layer",
                onClick = { onToggleLayerLock(sceneId, layer.id) }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (layer.kind == SceneLayerKind.IMAGE) "Image layer"
                    else if (layer.kind == SceneLayerKind.VIDEO) "Video layer"
                    else if (layer.kind == SceneLayerKind.CLOCK) "Clock widget"
                    else if (layer.kind == SceneLayerKind.TIMER) "Stream timer"
                    else if (layer.text.isBlank()) "(empty text)" else layer.text,
                    color = if (layer.enabled) p.text else p.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "z${layer.zOrder} • ${anchorLabels.getValue(layer.anchor)}" +
                        (if (layer.enabled) "" else " • hidden") +
                        (if (layer.locked) " • locked" else ""),
                    color = p.muted,
                    fontSize = 10.sp
                )
            }
            if (canMoveFront) {
                ClayIconButton(
                    icon = Icons.Rounded.ArrowUpward,
                    contentDescription = "Move toward front",
                    onClick = { onMoveLayer(sceneId, layer.id, true) }
                )
            }
            if (canMoveBack) {
                ClayIconButton(
                    icon = Icons.Rounded.ArrowDownward,
                    contentDescription = "Move toward back",
                    onClick = { onMoveLayer(sceneId, layer.id, false) }
                )
            }
            ClayIconButton(
                icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse layer controls" else "Expand layer controls",
                onClick = onToggleExpand
            )
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Remove layer",
                onClick = { onRemoveLayer(sceneId, layer.id) }
            )
        }
        if (expanded) {
            // K5 organize row: duplicate + jump to front/back (stepwise
            // arrows stay in the header).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClayButton(
                    label = "DUPLICATE",
                    onClick = { onDuplicateLayer(sceneId, layer.id) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.ContentCopy
                )
                ClayButton(
                    label = "TO FRONT",
                    onClick = { onMoveLayerToEdge(sceneId, layer.id, true) },
                    enabled = canMoveFront,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised
                )
                ClayButton(
                    label = "TO BACK",
                    onClick = { onMoveLayerToEdge(sceneId, layer.id, false) },
                    enabled = canMoveBack,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised
                )
            }
            if (layer.kind == SceneLayerKind.IMAGE) {
                ImageLayerThumbnail(
                    imageUri = layer.imageUri,
                    onReplace = { onReplaceImageLayer(sceneId, layer.id) }
                )
                ScaleModeRow(
                    selected = layer.scaleMode,
                    onSelect = { onLayerScaleMode(sceneId, layer.id, it) }
                )
            } else if (layer.kind == SceneLayerKind.VIDEO) {
                VideoLayerCard(
                    videoUri = layer.imageUri,
                    scaleMode = layer.scaleMode,
                    onScale = { onLayerScaleMode(sceneId, layer.id, it) },
                    onReplace = { onReplaceVideoLayer(sceneId, layer.id) },
                    sceneLive = sceneLive && layer.enabled,
                    videoPaused = videoPaused
                )
            } else if (layer.kind == SceneLayerKind.CLOCK || layer.kind == SceneLayerKind.TIMER) {
                Text(
                    text = if (layer.kind == SceneLayerKind.CLOCK) "Shows the current time (HH:MM)."
                    else "Counts up from stream start (HH:MM:SS).",
                    color = p.muted,
                    fontSize = 11.sp
                )
            } else {
                ClayTextField(
                    value = layer.text,
                    onValueChange = { onLayerText(sceneId, layer.id, it) },
                    label = "Overlay text (max $MAX_TEXT_LAYER_CHARS chars)"
                )
                if (linkedSource != null && !linkedSource.implicit) {
                    Text(
                        text = "Shared source — edits override for this scene only.",
                        color = p.muted,
                        fontSize = 11.sp
                    )
                }
            }
            // K2 source link controls.
            if (linkedSource != null) {
                Text(
                    text = "SOURCE: " + linkedSource.name +
                        if (linkedSource.implicit) " (auto — private to this layer)"
                        else " (shared ×$sourceRefCount)",
                    color = p.muted,
                    fontSize = 11.sp
                )
                if (layer.overrideText != null || layer.overrideUri != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Override active for this scene only.",
                            color = p.muted,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        ClayButton(
                            label = "CLEAR",
                            onClick = { onClearOverride(sceneId, layer.id) },
                            style = ClayButtonStyle.Raised
                        )
                    }
                }
                if (!linkedSource.implicit) {
                    ClayButton(
                        label = "UNLINK (KEEP CONTENT)",
                        onClick = { onUnlinkSource(sceneId, layer.id) },
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Close
                    )
                }
            } else if (layer.sourceId.isNotBlank()) {
                Text(
                    text = "Source missing — showing embedded content. Unlink to repair.",
                    color = p.muted,
                    fontSize = 11.sp
                )
                ClayButton(
                    label = "UNLINK (KEEP CONTENT)",
                    onClick = { onUnlinkSource(sceneId, layer.id) },
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Close
                )
            }
            if (linkCandidates.isNotEmpty()) {
                Text(
                    text = "LINK TO SHARED SOURCE:",
                    color = p.muted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp
                )
                linkCandidates.forEach { candidate ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = candidate.name + if (candidate.implicit) " (auto)" else "",
                            color = p.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        ClayButton(
                            label = "USE",
                            onClick = { onLinkSource(sceneId, layer.id, candidate.id) },
                            style = ClayButtonStyle.Raised,
                            icon = Icons.Rounded.Check
                        )
                    }
                }
            }
            AnimationSection(
                animation = layer.animation,
                onChange = { onLayerAnimation(sceneId, layer.id, it) }
            )
            ClayOptionGroup(
                title = "Position",
                options = anchorLabels.values.toList(),
                selected = anchorLabels.getValue(layer.anchor),
                onSelect = { label ->
                    val anchor = anchorLabels.entries.first { it.value == label }.key
                    onLayerAnchor(sceneId, layer.id, anchor)
                }
            )
            LayerSlider(
                label = "Margin",
                valueLabel = "${layer.marginPx} px",
                // Stored layers may carry codec-valid margins above the UI
                // range (foreign/corrupt prefs); coerce like the siblings.
                value = layer.marginPx.toFloat().coerceIn(0f, SCENE_LAYER_MAX_MARGIN_UI_PX.toFloat()),
                range = 0f..SCENE_LAYER_MAX_MARGIN_UI_PX.toFloat(),
                steps = 31,
                onChange = { onLayerMargin(sceneId, layer.id, it.roundToInt()) }
            )
            LayerSlider(
                label = "Maximum width",
                valueLabel = "${layer.maxWidthPx} px",
                value = layer.maxWidthPx.toFloat().coerceIn(
                    SCENE_LAYER_MIN_MAX_WIDTH_UI_PX.toFloat(),
                    SCENE_LAYER_MAX_MAX_WIDTH_UI_PX.toFloat()
                ),
                range = SCENE_LAYER_MIN_MAX_WIDTH_UI_PX.toFloat()..
                    SCENE_LAYER_MAX_MAX_WIDTH_UI_PX.toFloat(),
                steps = 31,
                onChange = { onLayerMaxWidth(sceneId, layer.id, it.roundToInt()) }
            )
            LayerSlider(
                label = "Opacity",
                valueLabel = "${(layer.alpha * 100f).roundToInt()}%",
                value = layer.alpha.coerceIn(0f, 1f),
                range = 0f..1f,
                steps = 19,
                onChange = { onLayerAlpha(sceneId, layer.id, it) }
            )
            if (layer.kind != SceneLayerKind.IMAGE && layer.kind != SceneLayerKind.VIDEO) {
                StyleSwatchRow(
                    title = "Text color",
                    options = textColorSwatches,
                    selected = layer.textColor,
                    onSelect = { onLayerTextColor(sceneId, layer.id, it ?: TEXT_COLOR_DEFAULT) }
                )
            }
            StyleSwatchRow(
                title = "Background",
                options = backgroundSwatches,
                selected = layer.backgroundColor,
                onSelect = { onLayerBackground(sceneId, layer.id, it) }
            )
            LayerSlider(
                label = "Border width",
                valueLabel = "${layer.borderWidthPx} px",
                value = layer.borderWidthPx.toFloat().coerceIn(0f, SCENE_BORDER_MAX_UI_PX.toFloat()),
                range = 0f..SCENE_BORDER_MAX_UI_PX.toFloat(),
                steps = 15,
                onChange = { onLayerBorderWidth(sceneId, layer.id, it.roundToInt()) }
            )
            StyleSwatchRow(
                title = "Border color",
                options = borderColorSwatches,
                selected = layer.borderColor,
                onSelect = { onLayerBorderColor(sceneId, layer.id, it ?: BORDER_COLOR_DEFAULT) }
            )
            LayerSlider(
                label = "Corner radius",
                valueLabel = "${layer.cornerRadiusPx} px",
                value = layer.cornerRadiusPx.toFloat().coerceIn(0f, SCENE_RADIUS_MAX_UI_PX.toFloat()),
                range = 0f..SCENE_RADIUS_MAX_UI_PX.toFloat(),
                steps = 15,
                onChange = { onLayerCornerRadius(sceneId, layer.id, it.roundToInt()) }
            )
            LayerSlider(
                label = "Shadow offset",
                valueLabel = "${layer.shadowOffsetPx} px",
                value = layer.shadowOffsetPx.toFloat().coerceIn(0f, SCENE_SHADOW_MAX_UI_PX.toFloat()),
                range = 0f..SCENE_SHADOW_MAX_UI_PX.toFloat(),
                steps = 15,
                onChange = { onLayerShadowOffset(sceneId, layer.id, it.roundToInt()) }
            )
            StyleSwatchRow(
                title = "Shadow color",
                options = shadowColorSwatches,
                selected = layer.shadowColor,
                onSelect = { onLayerShadowColor(sceneId, layer.id, it ?: SHADOW_COLOR_DEFAULT) }
            )
        }
    }
}

/**
 * J2 video layer card: poster thumbnail (honestly labeled — motion
 * plays only in the live stream), asset line (dims + duration +
 * size, each piece falling back honestly), playback state badge
 * from real derived signals, replace action, and the shared FIT/FILL
 * selector (the renderer honors it for video too).
 */
@Composable
private fun VideoLayerCard(
    videoUri: String?,
    scaleMode: SceneScaleMode,
    onScale: (SceneScaleMode) -> Unit,
    onReplace: () -> Unit,
    sceneLive: Boolean,
    videoPaused: Boolean
) {
    val p = LocalMgsPalette.current
    val context = LocalContext.current
    val poster = remember(videoUri) {
        if (videoUri == null) null
        else SceneVideoProbe.posterBitmap(context, videoUri, 256)?.asImageBitmap()
    }
    val assetLine = remember(videoUri) {
        if (videoUri == null) "No video selected"
        else videoAssetLineFor(context, videoUri)
    }
    val probeOk = remember(videoUri) {
        videoUri != null && SceneVideoProbe.probeSize(context, videoUri) != null
    }
    // Real derived signals only: probe truth + live/paused service
    // state. No live decode happens in the editor, so PLAYING means
    // "the live stream is showing this scene" — labeled as such.
    val badge = when {
        videoUri == null -> "NOT LOADED"
        !probeOk -> "FAILED"
        videoPaused && sceneLive -> "PAUSED"
        sceneLive -> "PLAYING IN LIVE STREAM"
        else -> "READY — PLAYS WHEN THE SCENE IS LIVE"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = badge, color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(text = assetLine, color = p.muted, fontSize = 11.sp)
        Text(
            text = "Poster preview — motion plays in the live stream.",
            color = p.muted,
            fontSize = 11.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = "Video poster frame",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.warning.copy(alpha = 0.14f))
                        .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (videoUri == null) "No video" else "Video unavailable",
                        color = p.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            ClayButton(
                label = "REPLACE",
                onClick = onReplace,
                style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Edit
            )
        }
        ScaleModeRow(selected = scaleMode, onSelect = onScale)
    }
}

/**
 * J2 video asset line: "<W> x <H> px - <M:SS> - <size>" from probe +
 * duration + document bytes. Each piece falls back independently; a
 * fully unprobable asset reports the reason. Never throws.
 */
private fun videoAssetLineFor(context: android.content.Context, videoUri: String): String {
    val dims = try {
        SceneVideoProbe.probeSize(context, videoUri)
    } catch (_: Exception) {
        null
    } ?: return "Video unavailable (moved, renamed, or permission revoked)"
    val duration = try {
        SceneVideoProbe.probeDurationMs(context, videoUri)
    } catch (_: Exception) {
        null
    }
    val durationText = if (duration == null) "length unknown" else formatDuration(duration)
    val bytes = try {
        val uri = android.net.Uri.parse(videoUri)
        if (uri == null) null
        else context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    } catch (_: Exception) {
        null
    }
    val sizeText = if (bytes == null) "size unknown" else formatBytes(bytes)
    return "${dims.widthPx} x ${dims.heightPx} px - $durationText - $sizeText"
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (seconds < 10) "$minutes:0$seconds" else "$minutes:$seconds"
}

private val transTypeLabels = mapOf(
    SceneTransitionType.CUT to "Cut",
    SceneTransitionType.CROSSFADE to "Crossfade",
    SceneTransitionType.FADE_THROUGH_BLACK to "Fade to black",
    SceneTransitionType.SLIDE_LEFT to "Slide left",
    SceneTransitionType.SLIDE_RIGHT to "Slide right",
    SceneTransitionType.SLIDE_UP to "Slide up",
    SceneTransitionType.SLIDE_DOWN to "Slide down",
    SceneTransitionType.WIPE_LEFT to "Wipe left",
    SceneTransitionType.WIPE_RIGHT to "Wipe right",
    SceneTransitionType.WIPE_UP to "Wipe up",
    SceneTransitionType.WIPE_DOWN to "Wipe down",
    SceneTransitionType.ZOOM_IN to "Zoom in",
    SceneTransitionType.ZOOM_OUT to "Zoom out"
)

/** Simplified demo box: anchor-grid fractions + short label. */
private data class DemoBox(val x: Float, val y: Float, val w: Float, val h: Float, val label: String)

private fun demoBoxFor(anchor: SceneOverlayAnchor, dupeIndex: Int, label: String): DemoBox {
    // 2x3 anchor diagram (fractions of the demo canvas): real layout
    // lives in the full preview below; this shows layer presence +
    // motion only (labeled as simplified).
    val w = 0.40f
    val h = 0.16f
    val col = when (anchor) {
        SceneOverlayAnchor.TOP_LEFT, SceneOverlayAnchor.BOTTOM_LEFT -> 0f
        SceneOverlayAnchor.CENTER -> 0.5f
        else -> 1f
    }
    val row = when (anchor) {
        SceneOverlayAnchor.TOP_LEFT, SceneOverlayAnchor.TOP_RIGHT -> 0f
        SceneOverlayAnchor.CENTER -> 1f
        else -> 2f
    }
    val x = (col * (1f - w) + dupeIndex * 0.04f).coerceIn(0f, 1f - w)
    val y = (row * (1f - h) / 2f + dupeIndex * 0.04f).coerceIn(0f, 1f - h)
    return DemoBox(x, y, w, h, label)
}

/**
 * J4 global switch effect (one per app, not per scene): type +
 * duration + easing, persisted write-through and attached to every
 * live scene switch. CUT (the default) is instant — duration/easing
 * and the demo hide, honestly showing there is nothing to tune.
 */
@Composable
private fun TransitionCard(
    transition: SceneTransition,
    demoScene: StreamScene?,
    onChange: (SceneTransition) -> Unit
) {
    val p = LocalMgsPalette.current
    fun update(
        type: SceneTransitionType = transition.type,
        durationMs: Int = transition.durationMs,
        easing: SceneAnimEasing = transition.easing
    ) {
        onChange(SceneTransition.of(type, durationMs, easing) ?: transition)
    }
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClaySectionLabel("Scene transition")
            Text(
                text = "Effect used when switching live scenes.",
                color = p.muted,
                fontSize = 12.sp
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                transTypeLabels.forEach { (type, label) ->
                    ClayButton(
                        label = label,
                        onClick = { update(type = type) },
                        style = if (type == transition.type) ClayButtonStyle.Filled
                            else ClayButtonStyle.Raised
                    )
                }
            }
            if (transition.type == SceneTransitionType.CUT) {
                Text(
                    text = "Cut switches instantly — nothing to preview.",
                    color = p.muted,
                    fontSize = 11.sp
                )
            } else {
                LayerSlider(
                    label = "Duration",
                    valueLabel = "%.1f s".format(
                        java.util.Locale.US, transition.durationMs / 1000f
                    ),
                    value = (transition.durationMs / 1000f).coerceIn(
                        MIN_TRANSITION_DURATION_MS / 1000f,
                        MAX_TRANSITION_DURATION_MS / 1000f
                    ),
                    range = (MIN_TRANSITION_DURATION_MS / 1000f)..
                        (MAX_TRANSITION_DURATION_MS / 1000f),
                    steps = 17,
                    onChange = {
                        update(durationMs = (it * 1000f).roundToInt().coerceIn(
                            MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS
                        ))
                    }
                )
                ClayOptionGroup(
                    title = "Easing",
                    options = animEasingLabels.values.toList(),
                    selected = animEasingLabels.getValue(transition.easing),
                    onSelect = { label ->
                        update(easing = animEasingLabels.entries.first { it.value == label }.key)
                    }
                )
                if (demoScene != null) {
                    TransitionDemoCanvas(transition = transition, scene = demoScene)
                }
            }
        }
    }
}

/**
 * J4 transition demo: simplified anchor-diagram boxes for the editing
 * scene over black, driven by the SAME pure transition clock +
 * geometry the live renderer samples (slides/zooms/wipes reuse the
 * tested functions; only the canvas differs). Plays once per tap.
 * Labeled exactly what it is — never live-rendering proof.
 */
@Composable
private fun TransitionDemoCanvas(transition: SceneTransition, scene: StreamScene) {
    val p = LocalMgsPalette.current
    val labelPaint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            color = android.graphics.Color.WHITE
        }
    }
    var playToken by remember(transition, scene.id) { mutableStateOf(0) }
    var demoElapsedMs by remember(transition, scene.id) { mutableStateOf<Long?>(null) }
    if (demoElapsedMs != null) {
        LaunchedEffect(playToken) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                delay(50L)
                val elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed > transition.durationMs + 400L) {
                    demoElapsedMs = null
                    break
                }
                demoElapsedMs = elapsed
            }
        }
    }
    val demoBoxes = remember(scene) {
        val enabled = scene.layers
            .filter { it.enabled }
            .sortedWith(compareBy({ it.zOrder }, { it.id }))
        val seenAnchors = mutableMapOf<SceneOverlayAnchor, Int>()
        enabled.map { layer ->
            val dupe = seenAnchors.getOrDefault(layer.anchor, 0)
            seenAnchors[layer.anchor] = dupe + 1
            val label = when (layer.kind) {
                SceneLayerKind.TEXT -> layer.text.take(14).ifBlank { "TEXT" }
                else -> layer.kind.name
            }
            demoBoxFor(layer.anchor, dupe, label)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ClayButton(
            label = if (demoElapsedMs == null) "PREVIEW TRANSITION" else "PLAYING…",
            onClick = {
                playToken += 1
                demoElapsedMs = 0L
            }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (scene.orientation == SceneDesignOrientation.PORTRAIT) 9f / 16f else 16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF101018))
                .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
        ) {
            androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                val elapsed = demoElapsedMs
                // Same pure clock the live blend samples (idle = rest).
                val e = if (elapsed == null) 1f else SceneTransitions.easedProgress(
                    transition, elapsed.coerceAtMost(transition.durationMs.toLong())
                )
                var boxAlpha = 1f
                val drawBoxes: DrawScope.() -> Unit = {
                    for (box in demoBoxes) {
                        val l = box.x * size.width
                        val t = box.y * size.height
                        val w = box.w * size.width
                        val h = box.h * size.height
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.10f * boxAlpha),
                            topLeft = androidx.compose.ui.geometry.Offset(l, t),
                            size = androidx.compose.ui.geometry.Size(w, h),
                            cornerRadius = CornerRadius(8f)
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.85f * boxAlpha),
                            topLeft = androidx.compose.ui.geometry.Offset(l, t),
                            size = androidx.compose.ui.geometry.Size(w, h),
                            cornerRadius = CornerRadius(8f),
                            style = Stroke(width = 2f)
                        )
                        labelPaint.alpha = (255f * boxAlpha).roundToInt().coerceIn(0, 255)
                        labelPaint.textSize = (size.width * 0.032f).coerceAtLeast(10f)
                        drawContext.canvas.nativeCanvas.drawText(
                            box.label, l + w / 2f,
                            t + h / 2f - (labelPaint.descent() + labelPaint.ascent()) / 2f,
                            labelPaint
                        )
                    }
                }
                when (transition.type) {
                    SceneTransitionType.CROSSFADE,
                    SceneTransitionType.FADE_THROUGH_BLACK -> {
                        // Entrance mirror: the demo fades in over
                        // black (live crossfades/fades the outgoing
                        // out over the incoming) — same clock.
                        boxAlpha = e
                        drawBoxes()
                    }
                    SceneTransitionType.SLIDE_LEFT,
                    SceneTransitionType.SLIDE_RIGHT,
                    SceneTransitionType.SLIDE_UP,
                    SceneTransitionType.SLIDE_DOWN -> {
                        // Mirrored entrance: incoming travels the
                        // reverse of the tested outgoing offsets.
                        val st = SceneTransitions.slideTransform(
                            transition.type, 1f - e, 1000, 1000
                        )
                        val dxPx = -(st?.dxPx ?: 0f) / 1000f * size.width
                        val dyPx = -(st?.dyPx ?: 0f) / 1000f * size.height
                        translate(dxPx, dyPx) { drawBoxes() }
                    }
                    SceneTransitionType.WIPE_LEFT,
                    SceneTransitionType.WIPE_RIGHT,
                    SceneTransitionType.WIPE_UP,
                    SceneTransitionType.WIPE_DOWN -> {
                        val r = SceneTransitions.wipeScissorTopDown(
                            transition.type, e,
                            size.width.roundToInt(), size.height.roundToInt()
                        )
                        if (r == null) {
                            drawBoxes()
                        } else {
                            clipRect(
                                r.x.toFloat(), r.y.toFloat(),
                                (r.x + r.w).toFloat(), (r.y + r.h).toFloat()
                            ) { drawBoxes() }
                        }
                    }
                    SceneTransitionType.ZOOM_IN,
                    SceneTransitionType.ZOOM_OUT -> {
                        val z = SceneTransitions.zoomFor(transition.type, 1f - e)
                        boxAlpha = e
                        scale(
                            z?.scale ?: 1f, z?.scale ?: 1f,
                            androidx.compose.ui.geometry.Offset(
                                size.width / 2f, size.height / 2f
                            )
                        ) { drawBoxes() }
                    }
                    SceneTransitionType.CUT -> drawBoxes()
                }
            }
            Text(
                text = "TRANSITION DEMO — NOT LIVE",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.4.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Text(
            text = "Simplified layout over black. Live switches blend two live scenes — timing, direction and easing match.",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}

private val animPresetLabels = mapOf(
    SceneAnimPreset.NONE to "None",
    SceneAnimPreset.FADE_IN to "Fade in",
    SceneAnimPreset.FADE_OUT to "Fade out",
    SceneAnimPreset.SLIDE_IN_LEFT to "Slide in left",
    SceneAnimPreset.SLIDE_IN_RIGHT to "Slide in right",
    SceneAnimPreset.SLIDE_IN_TOP to "Slide in top",
    SceneAnimPreset.SLIDE_IN_BOTTOM to "Slide in bottom",
    SceneAnimPreset.SLIDE_OUT_LEFT to "Slide out left",
    SceneAnimPreset.SLIDE_OUT_RIGHT to "Slide out right",
    SceneAnimPreset.SLIDE_OUT_TOP to "Slide out top",
    SceneAnimPreset.SLIDE_OUT_BOTTOM to "Slide out bottom",
    SceneAnimPreset.SCALE_IN to "Scale in",
    SceneAnimPreset.SCALE_OUT to "Scale out",
    SceneAnimPreset.PULSE to "Pulse",
    SceneAnimPreset.ZOOM to "Gentle zoom",
    SceneAnimPreset.DRIFT_LEFT to "Drift left",
    SceneAnimPreset.DRIFT_RIGHT to "Drift right",
    SceneAnimPreset.DRIFT_UP to "Drift up",
    SceneAnimPreset.DRIFT_DOWN to "Drift down",
    SceneAnimPreset.SPIN to "Spin"
)

private val animEasingLabels = mapOf(
    SceneAnimEasing.LINEAR to "Linear",
    SceneAnimEasing.EASE_IN to "Ease in",
    SceneAnimEasing.EASE_OUT to "Ease out",
    SceneAnimEasing.EASE_IN_OUT to "Ease in-out"
)

/**
 * J3 animation controls (every layer kind). Preset + duration +
 * delay + repeat + easing, persisted with the scene (codec v6) and
 * rendered by the GL compositor on the live stream. NONE stores
 * null (static). Every control maps 1:1 to a validated
 * SceneLayerAnimation — no unsupported options are shown.
 */
@Composable
private fun AnimationSection(
    animation: SceneLayerAnimation?,
    onChange: (SceneLayerAnimation?) -> Unit
) {
    val p = LocalMgsPalette.current
    val current = animation
    fun update(
        preset: SceneAnimPreset = current?.preset ?: SceneAnimPreset.FADE_IN,
        durationMs: Int = current?.durationMs ?: 1000,
        delayMs: Int = current?.delayMs ?: 0,
        repeat: SceneAnimRepeat = current?.repeat ?: SceneAnimRepeat.ONCE,
        easing: SceneAnimEasing = current?.easing ?: SceneAnimEasing.EASE_OUT
    ) {
        onChange(if (preset == SceneAnimPreset.NONE) null
            else SceneLayerAnimation.of(preset, durationMs, delayMs, repeat, easing))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 20 presets never fit the single-row ClayOptionGroup: a
        // wrapping row of clay buttons instead (selected = Filled).
        Text(
            text = "ANIMATION",
            color = p.muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val selectedPreset = current?.preset ?: SceneAnimPreset.NONE
            animPresetLabels.forEach { (preset, label) ->
                ClayButton(
                    label = label,
                    onClick = { update(preset = preset) },
                    style = if (preset == selectedPreset) ClayButtonStyle.Filled
                        else ClayButtonStyle.Raised
                )
            }
        }
        if (current != null) {
            LayerSlider(
                label = "Duration",
                valueLabel = "%.1f s".format(java.util.Locale.US, current.durationMs / 1000f),
                value = (current.durationMs / 1000f).coerceIn(0.1f, 10f),
                range = 0.1f..10f,
                steps = 98,
                onChange = { update(durationMs = (it * 1000f).roundToInt().coerceIn(100, 10000)) }
            )
            LayerSlider(
                label = "Delay",
                valueLabel = "%.1f s".format(java.util.Locale.US, current.delayMs / 1000f),
                value = (current.delayMs / 1000f).coerceIn(0f, 10f),
                range = 0f..10f,
                steps = 99,
                onChange = { update(delayMs = (it * 1000f).roundToInt().coerceIn(0, 10000)) }
            )
            ClayOptionGroup(
                title = "Repeat",
                options = listOf("Once", "Loop"),
                selected = if (current.repeat == SceneAnimRepeat.ONCE) "Once" else "Loop",
                onSelect = { label ->
                    update(repeat = if (label == "Loop") SceneAnimRepeat.LOOP else SceneAnimRepeat.ONCE)
                }
            )
            ClayOptionGroup(
                title = "Easing",
                options = animEasingLabels.values.toList(),
                selected = animEasingLabels.getValue(current.easing),
                onSelect = { label ->
                    update(easing = animEasingLabels.entries.first { it.value == label }.key)
                }
            )
        }
    }
}

/**
 * J1 FIT/FILL selector. FIT is the default (H6 aspect-fit);
 * FILL cover-crops to the full max-width frame. Surfaced only
 * for IMAGE layers, only where the renderer honors it.
 */
@Composable
private fun ScaleModeRow(selected: SceneScaleMode, onSelect: (SceneScaleMode) -> Unit) {
    val p = LocalMgsPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = "Scale", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        SceneScaleMode.entries.forEach { mode ->
            ClayButton(
                label = mode.name,
                onClick = { onSelect(mode) },
                style = if (mode == selected) ClayButtonStyle.Inset else ClayButtonStyle.Raised
            )
        }
    }
}

@Composable
private fun ImageLayerThumbnail(imageUri: String?, onReplace: () -> Unit) {
    val p = LocalMgsPalette.current
    val context = LocalContext.current
    val thumb = remember(imageUri) {
        if (imageUri == null) null
        else SceneImageLoader.loadThumbnailBitmap(context.contentResolver, imageUri, 256)?.asImageBitmap()
    }
    // J1 honest asset line: real dimensions + byte size, or the
    // reason when the asset cannot be inspected. Reads are
    // guarded — a revoked/renamed document reports, never throws.
    val assetLine = remember(imageUri) {
        if (imageUri == null) "No image selected"
        else assetLineFor(context, imageUri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = assetLine, color = p.muted, fontSize = 11.sp)
        Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = "Image layer thumbnail",
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.warning.copy(alpha = 0.14f))
                    .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Image unavailable",
                    color = p.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        ClayButton(
            label = "REPLACE",
            onClick = onReplace,
            style = ClayButtonStyle.Raised,
            icon = Icons.Rounded.Edit
        )
        }
    }
}

/**
 * J1 asset inspection line: "<W> x <H> - <size>" from a
 * bounds-only decode plus the document byte size. Every failure
 * mode returns a plain-English reason instead of throwing.
 */
private fun assetLineFor(context: android.content.Context, imageUri: String): String {
    val resolver = context.contentResolver
    val uri = try {
        android.net.Uri.parse(imageUri)
    } catch (_: Exception) {
        return "Unreadable image URI"
    } ?: return "Unreadable image URI"
    val dims = try {
        SceneImageLoader.decodeBounds(resolver, imageUri)
    } catch (_: Exception) {
        null
    } ?: return "Image unavailable (moved, renamed, or permission revoked)"
    val bytes = try {
        resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    } catch (_: Exception) {
        null
    } ?: return "${dims.widthPx} x ${dims.heightPx} px - size unknown"
    return "${dims.widthPx} x ${dims.heightPx} px - ${formatBytes(bytes)}"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

@Composable
private fun StyleSwatchRow(
    title: String,
    options: List<Int?>,
    selected: Int?,
    onSelect: (Int?) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            color = p.muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { color ->
                val isSelected = color == selected
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (color == null) Modifier.background(p.warning.copy(alpha = 0.14f))
                            else Modifier.background(Color(color))
                        )
                        .border(
                            if (isSelected) 2.dp else 1.dp,
                            if (isSelected) p.text else p.clayEdge.copy(alpha = 0.6f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(color) },
                    contentAlignment = Alignment.Center
                ) {
                    if (color == null) {
                        Text(
                            text = "None",
                            color = p.muted,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(
                text = label.uppercase(),
                color = p.muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel,
                color = p.text,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps
        )
    }
}

/**
 * Local 16:9 composition preview. Measures each layer's text with the
 * same `Paint` settings the renderer uses, places boxes with the real
 * H4 [ScenePreviewBoxes] math on a 1080p reference, and draws real
 * glyphs back-to-front with per-layer alpha. Disabled layers render as
 * ghost outlines (never streamed). Always labeled PREVIEW — NOT LIVE.
 */
/**
 * K3 canvas gestures (editor-only): tap selects (pure front-first
 * hit-test over the resolved quads), single-finger drag moves the
 * hit layer or pans the viewport when it starts on empty canvas,
 * two-finger pinch zooms about its centroid (centroid travel pans).
 * K4: drags starting on the SELECTED layer's handles resize (corners)
 * or rotate (top handle) through the same absolute-write funnel.
 * Layer writes are ABSOLUTE transforms from the gesture-start
 * snapshot (no drift); the activity clamps per field. The loop keys
 * on scene id only and reads boxes/layers via updated-state, so
 * animation recomputes never break a drag mid-stroke.
 */
private fun Modifier.canvasGestures(
    sceneId: String,
    boxesState: State<List<ScenePreviewBox>?>,
    layersState: State<List<StreamSceneLayer>>,
    viewportState: MutableState<SceneEditorViewport>,
    selectionState: MutableState<String?>,
    refWidthPx: Int,
    refHeightPx: Int,
    touchSlop: Float,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    onSelectLayer: (String?) -> Unit
): Modifier = pointerInput(sceneId) {
    // awaitEachGesture is the loop (one block run per down→all-up
    // gesture); the AwaitPointerEventScope receiver supplies size,
    // awaitFirstDown, and awaitPointerEvent.
    awaitEachGesture {
        val refW = refWidthPx.toFloat()
        val refH = refHeightPx.toFloat()
        val down = awaitFirstDown(requireUnconsumed = false)
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        if (w <= 0f || h <= 0f) return@awaitEachGesture
        val baseX = w / refW
        val baseY = h / refH
        // Hit-test once at down (quads are canvas-space).
        var hitId: String? = null
        var startTransform: SceneLayerTransform? = null
        val downBoxes = boxesState.value
        if (downBoxes != null) {
            val vp = viewportState.value
            val cx = vp.toCanvasX(down.position.x, w, refW)
            val cy = vp.toCanvasY(down.position.y, h, refH)
            val picks = downBoxes.filter { it.enabled }.map { box ->
                val q = FloatArray(8)
                var i = 0
                while (i < 8) {
                    q[i] = box.quad[i] * refW
                    q[i + 1] = box.quad[i + 1] * refH
                    i += 2
                }
                ScenePickQuad(box.id, q)
            }
            hitId = SceneTransformResolve.pickTopmost(picks, cx, cy)
            startTransform = layersState.value.firstOrNull { it.id == hitId }?.transform
        }
        // K5: locked layers reject geometry (drag pans like empty
        // canvas); tap-to-select still works (selection is separate).
        val hitLocked = layersState.value.firstOrNull { it.id == hitId }?.locked == true
        // K4: handle snapshot for the SELECTED layer. Handles belong
        // to the selection and only arm when the down ALSO hit it — a
        // front layer above the handles steals the gesture. Radius is
        // the screen touch size mapped to canvas (tappable at any zoom).
        var pendingHandle: SceneInspectorHandle? = null
        var handleCenterX = 0f
        var handleCenterY = 0f
        var handleCornerX = 0f
        var handleCornerY = 0f
        var handleStartAngle = 0f
        val selectedId = selectionState.value
        if (downBoxes != null && selectedId != null && hitId == selectedId && !hitLocked) {
            val selBox = downBoxes.firstOrNull { it.id == selectedId && it.enabled }
            if (selBox != null) {
                val vp = viewportState.value
                val cx = vp.toCanvasX(down.position.x, w, refW)
                val cy = vp.toCanvasY(down.position.y, h, refH)
                val q = FloatArray(8)
                var i = 0
                while (i < 8) {
                    q[i] = selBox.quad[i] * refW
                    q[i + 1] = selBox.quad[i + 1] * refH
                    i += 2
                }
                val layout = SceneInspector.handleLayout(q)
                val radiusCanvas = INSPECTOR_HANDLE_TOUCH_PX / (baseX * vp.zoom)
                val armed = SceneInspector.hitHandle(layout, cx, cy, radiusCanvas)
                if (armed != null) {
                    pendingHandle = armed
                    handleCenterX = SceneTransformResolve.quadCenterX(q)
                    handleCenterY = SceneTransformResolve.quadCenterY(q)
                    val ci = when (armed) {
                        SceneInspectorHandle.CORNER_BL -> 0
                        SceneInspectorHandle.CORNER_BR -> 1
                        SceneInspectorHandle.CORNER_TL -> 2
                        else -> 3
                    }
                    handleCornerX = layout.cornersPx[ci * 2]
                    handleCornerY = layout.cornersPx[ci * 2 + 1]
                    handleStartAngle =
                        SceneInspector.pointerAngleDeg(handleCenterX, handleCenterY, cx, cy)
                }
            }
        }
        var mode = 0 // 0 pending, 1 move, 2 pan, 3 pinch, 4 corner, 5 rotate
        var totalX = 0f
        var totalY = 0f
        var lastX = down.position.x
        var lastY = down.position.y
        var pinchDist = 0f
        var pinchX = 0f
        var pinchY = 0f
        var gestureDone = false
        while (!gestureDone) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                gestureDone = true
            } else if (pressed.size >= 2) {
                val ax = pressed[0].position.x
                val ay = pressed[0].position.y
                val bx = pressed[1].position.x
                val by = pressed[1].position.y
                val dist = sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by))
                val focusX = (ax + bx) / 2f
                val focusY = (ay + by) / 2f
                if (mode != 3) {
                    mode = 3
                    pinchDist = dist
                    pinchX = focusX
                    pinchY = focusY
                } else if (pinchDist > 1f && dist > 1f) {
                    val vp = viewportState.value
                    val zoomed = vp.zoomAt(focusX, focusY, dist / pinchDist, w, h, refW, refH)
                    // Centroid travel pans on top of the anchored zoom.
                    val panX = (focusX - pinchX) / (baseX * zoomed.zoom)
                    val panY = (focusY - pinchY) / (baseY * zoomed.zoom)
                    viewportState.value = zoomed.copy(
                        centerX = zoomed.centerX - panX,
                        centerY = zoomed.centerY - panY
                    )
                    pinchDist = dist
                    pinchX = focusX
                    pinchY = focusY
                }
                pressed.forEach { it.consume() }
            } else {
                val change = pressed[0]
                // Manual deltas from `position` (stable API across
                // Compose versions — no positionChange() shape dep).
                val dx = change.position.x - lastX
                val dy = change.position.y - lastY
                lastX = change.position.x
                lastY = change.position.y
                totalX += dx
                totalY += dy
                if (mode == 0 && sqrt(totalX * totalX + totalY * totalY) > touchSlop) {
                    mode = if (hitId != null && startTransform != null && !hitLocked) {
                        when (pendingHandle) {
                            SceneInspectorHandle.ROTATE -> 5
                            SceneInspectorHandle.CORNER_BL, SceneInspectorHandle.CORNER_BR,
                            SceneInspectorHandle.CORNER_TL, SceneInspectorHandle.CORNER_TR -> 4
                            null -> 1
                        }
                    } else 2
                }
                val st = startTransform
                val hid = hitId
                if (mode == 1 && hid != null && st != null) {
                    val vp = viewportState.value
                    onUpdateLayerTransform(
                        sceneId, hid,
                        st.copy(
                            dxPx = st.dxPx + (totalX / (baseX * vp.zoom)).roundToInt(),
                            dyPx = st.dyPx + (totalY / (baseY * vp.zoom)).roundToInt()
                        )
                    )
                    change.consume()
                } else if ((mode == 4 || mode == 5) && hid != null && st != null) {
                    // K4 handle drags: absolute writes from the
                    // gesture-start snapshot (same no-drift funnel).
                    val vp = viewportState.value
                    val px = vp.toCanvasX(change.position.x, w, refW)
                    val py = vp.toCanvasY(change.position.y, h, refH)
                    onUpdateLayerTransform(
                        sceneId, hid,
                        if (mode == 4) {
                            st.copy(
                                scalePct = SceneInspector.scaleForCornerDrag(
                                    handleCenterX, handleCenterY,
                                    handleCornerX, handleCornerY,
                                    st.scalePct, px, py
                                )
                            )
                        } else {
                            st.copy(
                                rotDeg = SceneInspector.rotationForRotateDrag(
                                    handleCenterX, handleCenterY,
                                    handleStartAngle, st.rotDeg, px, py
                                )
                            )
                        }
                    )
                    change.consume()
                } else if (mode == 2) {
                    val vp = viewportState.value
                    viewportState.value = vp.copy(
                        centerX = vp.centerX - dx / (baseX * vp.zoom),
                        centerY = vp.centerY - dy / (baseY * vp.zoom)
                    )
                    change.consume()
                }
                // mode 3 with one finger left: hold still (no jump).
            }
            if (event.changes.all { !it.pressed }) gestureDone = true
        }
        if (mode == 0) {
            // Tap (never left touch slop): select, else deselect.
            // The card expands the selected layer's row (inspector).
            selectionState.value = hitId
            onSelectLayer(hitId)
        }
    }
}

/**
 * K4 layer inspector (editor-only): numeric geometry for the selected
 * layer. X/Y are the resolved home-center in reference-canvas pixels,
 * W/H the resolved frame size (aspect-locked: one degree of freedom),
 * scale/rotation direct. Every conversion routes through the shared
 * pure [SceneInspector] core and every write is an ABSOLUTE transform
 * through [onUpdateLayerTransform] — the same funnel as drags, so
 * numeric edits and direct manipulation can never disagree. Drafts
 * reset whenever the layer transform changes externally (drag writes
 * flow back into the fields); APPLY commits all four frame fields at
 * once, sliders apply immediately.
 */
@Composable
private fun LayerInspector(
    sceneId: String,
    layer: StreamSceneLayer,
    spec: SceneOverlaySpec,
    measuredPx: SceneSizePx,
    refWidthPx: Int,
    refHeightPx: Int,
    orientationLabel: String,
    sourceName: String?,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit
) {
    val p = LocalMgsPalette.current
    val canvas = remember(refWidthPx, refHeightPx) { SceneCanvas(refWidthPx, refHeightPx) }
    val anchorRect = remember(canvas, measuredPx, spec) {
        SceneOverlayStack.placeRect(canvas, measuredPx, spec)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .then(clayInsetModifier(RoundedCornerShape(22.dp), rim = false))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "INSPECTOR",
            color = p.muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        Text(
            text = (when (layer.kind) {
                SceneLayerKind.IMAGE -> "Image layer"
                SceneLayerKind.VIDEO -> "Video layer"
                SceneLayerKind.CLOCK -> "Clock widget"
                SceneLayerKind.TIMER -> "Stream timer"
                SceneLayerKind.TEXT -> if (layer.text.isBlank()) "Text layer" else layer.text
            }) + " • " + layer.id,
            color = p.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = if (sourceName == null) "Standalone placement (content stored on the layer)"
            else "Source: $sourceName (edits here move only this placement)",
            color = p.muted,
            fontSize = 11.sp
        )
        // K5: locked layers show identity only — geometry edits stay
        // rejected (unlock in the layer row).
        if (layer.locked) {
            Text(
                text = "Locked — unlock in the layer row to edit geometry.",
                color = p.warning,
                fontSize = 11.sp
            )
            return@Column
        }
        if (anchorRect == null) {
            Text(
                text = "Placement invalid — anchor geometry unavailable.",
                color = p.warning,
                fontSize = 11.sp
            )
            return@Column
        }
        Text(
            text = "Pixels on $refWidthPx × $refHeightPx $orientationLabel canvas" +
                " • X/Y = frame center • aspect locked",
            color = p.muted,
            fontSize = 10.sp
        )
        val quad = remember(anchorRect, layer.transform) {
            FloatArray(8).also { SceneInspector.homeQuad(anchorRect, layer.transform, it) }
        }
        val cx = SceneTransformResolve.quadCenterX(quad)
        val cy = SceneTransformResolve.quadCenterY(quad)
        val frameSize = SceneInspector.homeSizePx(quad)
        val actualX = cx.roundToInt()
        val actualY = cy.roundToInt()
        val actualW = frameSize.first.roundToInt()
        val actualH = frameSize.second.roundToInt()
        // Drafts follow external writes (drags) via the transform key;
        // the apply counter re-syncs after each commit (incl. no-ops).
        var applyCount by remember(layer.id) { mutableStateOf(0) }
        var draftX by remember(layer.id, layer.transform, applyCount) {
            mutableStateOf(actualX.toString())
        }
        var draftY by remember(layer.id, layer.transform, applyCount) {
            mutableStateOf(actualY.toString())
        }
        var draftW by remember(layer.id, layer.transform, applyCount) {
            mutableStateOf(actualW.toString())
        }
        var draftH by remember(layer.id, layer.transform, applyCount) {
            mutableStateOf(actualH.toString())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClayTextField(
                value = draftX,
                onValueChange = { draftX = it },
                label = "X (center px)",
                modifier = Modifier.weight(1f),
                mono = true
            )
            ClayTextField(
                value = draftY,
                onValueChange = { draftY = it },
                label = "Y (center px)",
                modifier = Modifier.weight(1f),
                mono = true
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClayTextField(
                value = draftW,
                onValueChange = { draftW = it },
                label = "Width (px)",
                modifier = Modifier.weight(1f),
                mono = true
            )
            ClayTextField(
                value = draftH,
                onValueChange = { draftH = it },
                label = "Height (px)",
                modifier = Modifier.weight(1f),
                mono = true
            )
        }
        val clean = layer.transform.sanitized()
        LayerSlider(
            label = "Scale",
            valueLabel = "${clean.scalePct}%",
            value = clean.scalePct.toFloat(),
            range = 1f..400f,
            steps = 399,
            onChange = {
                onUpdateLayerTransform(
                    sceneId, layer.id,
                    SceneInspector.transformForScale(layer.transform, it.roundToInt())
                )
            }
        )
        LayerSlider(
            label = "Rotation",
            valueLabel = "${clean.normalizedRot()}°",
            value = clean.normalizedRot().toFloat(),
            range = 0f..359f,
            steps = 358,
            onChange = {
                onUpdateLayerTransform(
                    sceneId, layer.id,
                    SceneInspector.transformForRotation(layer.transform, it.roundToInt())
                )
            }
        )
        ClayButtonRow {
            ClayButton(
                label = "APPLY GEOMETRY",
                onClick = {
                    val applied = SceneInspector.transformForFrame(
                        anchorRect, layer.transform,
                        SceneInspector.parseInt(draftX, Int.MIN_VALUE, Int.MAX_VALUE, actualX).toFloat(),
                        SceneInspector.parseInt(draftY, Int.MIN_VALUE, Int.MAX_VALUE, actualY).toFloat(),
                        SceneInspector.parseInt(draftW, 1, Int.MAX_VALUE, actualW),
                        SceneInspector.parseInt(draftH, 1, Int.MAX_VALUE, actualH)
                    )
                    onUpdateLayerTransform(sceneId, layer.id, applied)
                    applyCount++
                },
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Filled,
                icon = Icons.Rounded.Check
            )
            ClayButton(
                label = "RESET",
                onClick = {
                    onUpdateLayerTransform(sceneId, layer.id, SceneLayerTransform.IDENTITY)
                },
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
        }
        Text(
            text = "Content, style and effects live in the expanded layer row below.",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ScenePreviewCanvas(
    scene: StreamScene,
    streamOrientation: String,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    sources: List<StreamSceneSource>,
    onSelectLayer: (String?) -> Unit
) {
    val p = LocalMgsPalette.current
    val measurePaint = remember { Paint().apply { isAntiAlias = true } }
    val drawPaint = remember { Paint().apply { isAntiAlias = true } }
    val previewContext = LocalContext.current
    val previewResolver = previewContext.contentResolver
    val badgePaint = remember { Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER } }
    val refCanvas = remember(scene.orientation) { SceneCanvasProfile.referenceCanvas(scene.orientation) }
    val refWidthPx = refCanvas.widthPx
    val refHeightPx = refCanvas.heightPx
    val textSize = SceneTextLayerLayout.textSizePxFor(refHeightPx).toFloat()
    val measured = remember(scene) {
        measurePaint.textSize = textSize
        scene.layers.mapNotNull { layer ->
            val spec = layer.toOverlaySpec() ?: return@mapNotNull null
            if (spec.kind == SceneLayerKind.IMAGE || spec.kind == SceneLayerKind.VIDEO) {
                val uri = spec.imageUri ?: return@mapNotNull null
                // J2: video previews measure from probed display dims
                // (rotation applied) — same FIT/FILL math as images.
                val dims = if (spec.kind == SceneLayerKind.VIDEO) {
                    SceneVideoProbe.probeSize(previewContext, uri)
                } else {
                    SceneImageLoader.decodeBounds(previewResolver, uri)
                } ?: return@mapNotNull null
                // J1: FILL previews the same full-bounds frame the
                // renderer composes; FIT keeps the H6 aspect fit.
                val size = if (spec.scaleMode == SceneScaleMode.FILL) {
                    SceneImageLayer.fillSize(
                        spec.maxWidthPx, refHeightPx - spec.marginPx * 2,
                        refWidthPx - spec.marginPx * 2, refHeightPx - spec.marginPx * 2
                    )
                } else {
                    SceneImageLayer.measuredSize(
                        dims.widthPx, dims.heightPx, spec.maxWidthPx,
                        refHeightPx - spec.marginPx * 2
                    )
                } ?: return@mapNotNull null
                val styled = SceneLayerStyle.styledSize(
                    size, spec.borderWidthPx, spec.shadowOffsetPx
                ) ?: return@mapNotNull null
                Triple(spec, styled, "")
            } else {
                // H9: widgets measure the shared worst-case box (stable
                // placement, same as the renderer); glyphs tick below.
                val measureContent = when (spec.kind) {
                    SceneLayerKind.CLOCK -> SceneClockWidgets.WALL_CLOCK_WORST_CASE
                    SceneLayerKind.TIMER -> SceneClockWidgets.TIMER_WORST_CASE
                    else -> layer.text
                }
                val bounds = android.graphics.Rect()
                measurePaint.getTextBounds(measureContent, 0, measureContent.length, bounds)
                val size = SceneLayerStyle.styledSize(
                    SceneSizePx(bounds.width(), bounds.height()),
                    spec.borderWidthPx, spec.shadowOffsetPx
                ) ?: return@mapNotNull null
                Triple(spec, size, layer.text)
            }
        }
    }
    // H9 honest preview tick — recomposes each second only while a
    // dynamic layer is present. CLOCK shows real wall time; TIMER
    // counts from preview start as a live demo (labeled PREVIEW).
    val hasDynamicWidgets = remember(measured) {
        measured.any {
            it.first.kind == SceneLayerKind.CLOCK || it.first.kind == SceneLayerKind.TIMER
        }
    }
    var tickWallMs by remember(hasDynamicWidgets) { mutableStateOf(System.currentTimeMillis()) }
    var tickElapsedMs by remember(hasDynamicWidgets) { mutableStateOf(SystemClock.elapsedRealtime()) }
    val previewStartElapsedMs = remember(hasDynamicWidgets) { SystemClock.elapsedRealtime() }
    val previewZone = remember { ZoneId.systemDefault() }
    if (hasDynamicWidgets) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000L)
                tickWallMs = System.currentTimeMillis()
                tickElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }
    // J3 animated preview — recomposes at 20 fps only while an
    // enabled animated layer exists (same elapsed clock the live
    // GL renderer ticks on; static scenes recompose nothing
    // extra). Any scene edit replays every layer animation from
    // the same start instant, so timing edits are visible at once.
    val hasAnimatedLayers = remember(measured) {
        measured.any { it.first.enabled && it.first.animation != null }
    }
    var tickAnimElapsedMs by remember(hasAnimatedLayers) {
        mutableStateOf(SystemClock.elapsedRealtime())
    }
    val animStartElapsedMs = remember(measured) { SystemClock.elapsedRealtime() }
    if (hasAnimatedLayers) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(50L)
                tickAnimElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }
    // K3 editor-only canvas state: selection + viewport live in
    // composition only — never persisted, encoded, or streamed
    // (structural isolation pins in SceneTransformTest).
    val viewportState = remember(scene.id) {
        mutableStateOf(SceneEditorViewport.default(refWidthPx, refHeightPx))
    }
    var viewport by viewportState
    val selectionState = remember(scene.id) { mutableStateOf<String?>(null) }
    var selectedLayerId by selectionState
    val enabledCount = scene.layers.count { it.enabled }
    val droppedCount = enabledCount - measured.count { it.first.enabled }
    // K3: layout samples animation through the same pure calls as
    // GL (static inner, animation outer) — the Canvas below only maps
    // the resolved quads to pixels, never recalculates geometry.
    val boxes = remember(measured, tickAnimElapsedMs) {
        ScenePreviewBoxes.layout(
            refWidthPx,
            refHeightPx,
            measured.map { SceneOverlayLayerInput(it.first, it.second) },
            tickAnimElapsedMs - animStartElapsedMs
        )
    }
    val textById = remember(measured, tickWallMs, tickElapsedMs) {
        measured.associate {
            it.first.id to when (it.first.kind) {
                SceneLayerKind.CLOCK -> SceneClockWidgets.formatWallClock(tickWallMs, previewZone)
                SceneLayerKind.TIMER -> SceneClockWidgets.formatElapsed(previewStartElapsedMs, tickElapsedMs)
                else -> it.third
            }
        }
    }
    val kindById = remember(measured) { measured.associate { it.first.id to it.first.kind } }
    // K5: lock lives on the layer (editor-only, never in specs).
    val lockedById = remember(scene) { scene.layers.associate { it.id to it.locked } }
    val specById = remember(measured) { measured.associate { it.first.id to it.first } }
    val imageById = remember(measured) {
        measured.filter {
            it.first.kind == SceneLayerKind.IMAGE || it.first.kind == SceneLayerKind.VIDEO
        }.associate { triple ->
            val uri = triple.first.imageUri
            triple.first.id to if (uri == null) null
            else if (triple.first.kind == SceneLayerKind.VIDEO) {
                SceneVideoProbe.posterBitmap(previewContext, uri, 512)?.asImageBitmap()
            } else {
                SceneImageLoader.loadThumbnailBitmap(previewResolver, uri, 512)?.asImageBitmap()
            }
        }
    }
    // Phase I: honest mismatch note when the explicit stream output
    // differs from the scene canvas (AUTO follows the device: no claim).
    val mismatchHint = remember(scene.orientation, streamOrientation) {
        when {
            streamOrientation != "PORTRAIT" && streamOrientation != "LANDSCAPE" -> null
            (streamOrientation == "PORTRAIT") ==
                (scene.orientation == SceneDesignOrientation.PORTRAIT) -> null
            scene.orientation == SceneDesignOrientation.PORTRAIT ->
                "Scene is portrait but stream output is landscape — layers are capped to fit."
            else -> "Scene is landscape but stream output is portrait — layers are capped to fit."
        }
    }
    // Gesture loop reads (fresh via updated-state; the loop itself
    // keys on scene.id only, so 20fps anim recomputes never break a
    // drag mid-stroke).
    val boxesForGestures = rememberUpdatedState(boxes)
    val layersForGestures = rememberUpdatedState(scene.layers)
    val viewConfig = LocalViewConfiguration.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        mismatchHint?.let {
            Text(text = it, color = p.muted, fontSize = 11.sp)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "CANVAS — tap to select, drag to move, handles resize/rotate, pinch to zoom",
                color = p.muted,
                fontSize = 10.sp,
                modifier = Modifier.weight(1f)
            )
            if (viewport != SceneEditorViewport.default(refWidthPx, refHeightPx)) {
                ClayButton(
                    label = "RESET VIEW",
                    onClick = {
                        viewport = SceneEditorViewport.default(refWidthPx, refHeightPx)
                    },
                    style = ClayButtonStyle.Raised
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (scene.orientation == SceneDesignOrientation.PORTRAIT) 9f / 16f else 16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF101018))
                .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .canvasGestures(
                    sceneId = scene.id,
                    boxesState = boxesForGestures,
                    layersState = layersForGestures,
                    viewportState = viewportState,
                    selectionState = selectionState,
                    refWidthPx = refWidthPx,
                    refHeightPx = refHeightPx,
                    touchSlop = viewConfig.touchSlop,
                    onUpdateLayerTransform = onUpdateLayerTransform,
                    onSelectLayer = onSelectLayer
                )
        ) {
            if (boxes == null) {
                Text(
                    text = "Preview unavailable: invalid composition. The stream would use the default source.",
                    color = p.warning,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            } else if (boxes.none { it.enabled }) {
                Text(
                    text = if (boxes.isEmpty()) "No layers to preview" else "All layers hidden",
                    color = p.muted,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (boxes != null) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val scale = size.width / refWidthPx.toFloat()
                    val baseY = size.height / refHeightPx.toFloat()
                    // K3 editor viewport (translate then scale: exact at
                    // zoom 1 with no singularity). Matches
                    // SceneEditorViewport.toScreen term-for-term; the
                    // quads themselves stay canvas-space (parity-safe).
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.translate(
                        size.width / 2f - viewport.centerX * scale * viewport.zoom,
                        size.height / 2f - viewport.centerY * baseY * viewport.zoom
                    )
                    drawContext.canvas.nativeCanvas.scale(viewport.zoom, viewport.zoom)
                    for (box in boxes) {
                        // K3: the box quad is fully resolved (static +
                        // sampled animation, same pure core as GL). Map
                        // normalized→px, then derive the draw frame via
                        // the shared pure function — never recompute.
                        val quadPx = FloatArray(8)
                        var qi = 0
                        while (qi < 8) {
                            quadPx[qi] = box.quad[qi] * size.width
                            quadPx[qi + 1] = box.quad[qi + 1] * size.height
                            qi += 2
                        }
                        val frame = SceneTransformResolve.drawFrameFromQuad(quadPx)
                        val left = frame.cx - frame.halfW
                        val top = frame.cy - frame.halfH
                        val right = frame.cx + frame.halfW
                        val bottom = frame.cy + frame.halfH
                        val glyphs = textById[box.id].orEmpty()
                        val drawAlpha = box.drawAlpha
                        val rotDeg = frame.rotDeg
                        if (rotDeg != 0f) {
                            drawContext.canvas.nativeCanvas.save()
                            drawContext.canvas.nativeCanvas.rotate(
                                rotDeg, frame.cx, frame.cy
                            )
                        }
                        if (box.enabled) {
                            val style = specById[box.id]
                            val borderPx = (style?.borderWidthPx ?: 0) * scale
                            val shadowPx = (style?.shadowOffsetPx ?: 0) * scale
                            val radiusPx = CornerRadius(
                                ((style?.cornerRadiusPx ?: 0) * scale).coerceAtMost(
                                    minOf(right - left, bottom - top) / 2f
                                )
                            )
                            if (style != null && shadowPx > 0f) {
                                drawRoundRect(
                                    color = Color(style.shadowColor),
                                    topLeft = androidx.compose.ui.geometry.Offset(left + shadowPx, top + shadowPx),
                                    size = androidx.compose.ui.geometry.Size(right - left - shadowPx, bottom - top - shadowPx),
                                    cornerRadius = radiusPx,
                                    alpha = drawAlpha
                                )
                            }
                            val bg = style?.backgroundColor
                            if (style != null && bg != null) {
                                drawRoundRect(
                                    color = Color(bg),
                                    topLeft = androidx.compose.ui.geometry.Offset(left, top),
                                    size = androidx.compose.ui.geometry.Size(right - left - shadowPx, bottom - top - shadowPx),
                                    cornerRadius = radiusPx,
                                    alpha = drawAlpha
                                )
                            }
                            if (style != null && borderPx > 0f) {
                                drawRoundRect(
                                    color = Color(style.borderColor),
                                    topLeft = androidx.compose.ui.geometry.Offset(left + borderPx / 2f, top + borderPx / 2f),
                                    size = androidx.compose.ui.geometry.Size(
                                        right - left - shadowPx - borderPx,
                                        bottom - top - shadowPx - borderPx
                                    ),
                                    cornerRadius = radiusPx,
                                    style = Stroke(width = borderPx),
                                    alpha = drawAlpha
                                )
                            }
                            if (bg == null) {
                                drawRect(
                                    color = Color.White.copy(alpha = 0.14f * drawAlpha),
                                    topLeft = androidx.compose.ui.geometry.Offset(left, top),
                                    size = androidx.compose.ui.geometry.Size(right - left, bottom - top)
                                )
                            }
                            drawRect(
                                color = Color.White.copy(alpha = 0.65f * drawAlpha),
                                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                                style = Stroke(width = 2f)
                            )
                            if (kindById[box.id] == SceneLayerKind.IMAGE ||
                                kindById[box.id] == SceneLayerKind.VIDEO
                            ) {
                                val image = imageById[box.id]
                                if (image != null) {
                                    val dw = (right - left - borderPx * 2f - shadowPx).roundToInt().coerceAtLeast(1)
                                    val dh = (bottom - top - borderPx * 2f - shadowPx).roundToInt().coerceAtLeast(1)
                                    // J1: FILL crops the same centered
                                    // cover rect the renderer draws.
                                    val crop = if (specById[box.id]?.scaleMode == SceneScaleMode.FILL) {
                                        SceneImageLayer.fillCrop(image.width, image.height, dw, dh)
                                    } else null
                                    drawImage(
                                        image = image,
                                        srcOffset = if (crop == null) IntOffset.Zero
                                            else IntOffset(crop.left, crop.top),
                                        srcSize = if (crop == null) IntSize(image.width, image.height)
                                            else IntSize(crop.right - crop.left, crop.bottom - crop.top),
                                        dstOffset = IntOffset(
                                            (left + borderPx).roundToInt(),
                                            (top + borderPx).roundToInt()
                                        ),
                                        dstSize = IntSize(dw, dh),
                                        alpha = drawAlpha
                                    )
                                }
                            } else {
                                drawPaint.color = style?.textColor ?: android.graphics.Color.WHITE
                                drawPaint.alpha = (drawAlpha * 255f).roundToInt().coerceIn(0, 255)
                                drawPaint.textSize = textSize * scale
                                drawContext.canvas.nativeCanvas.drawText(
                                    glyphs, left + borderPx,
                                    bottom - shadowPx - borderPx - drawPaint.descent(), drawPaint
                                )
                            }
                        } else {
                            drawRect(
                                color = Color.White.copy(alpha = 0.25f),
                                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                                style = Stroke(width = 2f)
                            )
                            badgePaint.color = android.graphics.Color.WHITE
                            badgePaint.alpha = 160
                            badgePaint.textSize = 22f * scale.coerceAtLeast(0.2f)
                            drawContext.canvas.nativeCanvas.drawText(
                                "OFF", (left + right) / 2f, (top + bottom) / 2f, badgePaint
                            )
                        }
                        // K3 selection ring (editor chrome only —
                        // Canvas-local, never in specs or the stream).
                        if (box.id == selectedLayerId && box.enabled) {
                            drawRect(
                                color = Color.White.copy(alpha = 0.9f),
                                topLeft = androidx.compose.ui.geometry.Offset(left - 5f, top - 5f),
                                size = androidx.compose.ui.geometry.Size(
                                    right - left + 10f, bottom - top + 10f
                                ),
                                style = Stroke(width = 3f)
                            )
                        }
                        if (rotDeg != 0f) {
                            drawContext.canvas.nativeCanvas.restore()
                        }
                        // K4 handles (editor chrome only — Canvas-local,
                        // drawn in absolute canvas space after restore).
                        if (box.id == selectedLayerId && box.enabled &&
                            lockedById[box.id] != true &&
                            frame.halfW > 0f && frame.halfH > 0f
                        ) {
                            val handleLayout = SceneInspector.handleLayout(quadPx)
                            val handleR = (12f / viewport.zoom).coerceAtLeast(7f)
                            drawLine(
                                color = Color.White.copy(alpha = 0.9f),
                                start = androidx.compose.ui.geometry.Offset(
                                    handleLayout.topCenterXPx, handleLayout.topCenterYPx
                                ),
                                end = androidx.compose.ui.geometry.Offset(
                                    handleLayout.rotateXPx, handleLayout.rotateYPx
                                ),
                                strokeWidth = 3f
                            )
                            var hi = 0
                            while (hi < 8) {
                                val hp = androidx.compose.ui.geometry.Offset(
                                    handleLayout.cornersPx[hi], handleLayout.cornersPx[hi + 1]
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.95f),
                                    radius = handleR,
                                    center = hp
                                )
                                drawCircle(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    radius = handleR,
                                    center = hp,
                                    style = Stroke(width = 2f)
                                )
                                hi += 2
                            }
                            val rp = androidx.compose.ui.geometry.Offset(
                                handleLayout.rotateXPx, handleLayout.rotateYPx
                            )
                            drawCircle(
                                color = Color.White,
                                radius = handleR * 1.25f,
                                center = rp
                            )
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.55f),
                                radius = handleR * 1.25f,
                                center = rp,
                                style = Stroke(width = 2f)
                            )
                        }
                        badgePaint.color = android.graphics.Color.BLACK
                        badgePaint.alpha = 200
                        badgePaint.textSize = 20f * scale.coerceAtLeast(0.2f)
                        val badgeCx = (right - 26f * scale).coerceAtLeast(left + 12f * scale)
                        drawContext.canvas.nativeCanvas.drawText(
                            "z${box.zOrder}", badgeCx, top + 24f * scale, badgePaint
                        )
                    }
                    drawContext.canvas.nativeCanvas.restore()
                }
            }
            Text(
                text = "PREVIEW — NOT LIVE",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.4.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        // K4 inspector: numeric geometry for the selection (clears
        // safely when the selected layer is gone).
        val effectiveSelection =
            SceneInspector.resolveSelection(scene.layers.map { it.id }, selectedLayerId)
        val inspectedLayer = scene.layers.firstOrNull { it.id == effectiveSelection }
        val inspectedSpec = specById[effectiveSelection]
        val inspectedMeasured = measured.firstOrNull { it.first.id == effectiveSelection }?.second
        if (inspectedLayer != null && inspectedSpec != null && inspectedMeasured != null) {
            val srcId = inspectedLayer.sourceId
            LayerInspector(
                sceneId = scene.id,
                layer = inspectedLayer,
                spec = inspectedSpec,
                measuredPx = inspectedMeasured,
                refWidthPx = refWidthPx,
                refHeightPx = refHeightPx,
                orientationLabel = if (scene.orientation == SceneDesignOrientation.PORTRAIT) "PORTRAIT" else "LANDSCAPE",
                sourceName = if (srcId.isBlank()) null
                else sources.firstOrNull { it.id == srcId }?.name ?: "(missing)",
                onUpdateLayerTransform = onUpdateLayerTransform
            )
        }
        if (droppedCount > 0) {
            Text(
                text = "$droppedCount layer(s) hidden: empty, invalid, or unloadable layers are never streamed.",
                color = p.warning,
                fontSize = 11.sp
            )
        }
        Text(
            text = if (hasAnimatedLayers)
                "1080p-reference layout • animated preview: same timing engine as the stream"
            else "1080p-reference layout • top badge is draw order (z1 = back)",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}
