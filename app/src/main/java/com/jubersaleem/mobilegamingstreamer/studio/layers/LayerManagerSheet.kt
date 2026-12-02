package com.jubersaleem.mobilegamingstreamer.studio.layers

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.LayerManagerPolicy
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STATIC_OVERLAY_LAYERS
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import kotlin.math.roundToInt

/**
 * R6 Layer Manager: the old inline rows (list + expand + 35
 * callbacks) replaced by a bottom sheet over the shared
 * [LayerManagerPolicy] core. Front-first order, drag-to-reorder
 * plus stepper arrows, visibility/lock toggles, tap-to-select,
 * duplicate/delete for the selection, and the seven add actions.
 * Every mutation rides the existing activity funnels (K5
 * normalizedZ + persist); the sheet holds no layer state beyond
 * the transient drag id. Row detail editing (text, style,
 * source-link, animation) moves to the R8 inspector sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerManagerSheet(
    scene: StreamScene,
    selectedLayerId: String?,
    onSelectLayer: (String?) -> Unit,
    onAddLayer: (String) -> Unit,
    onAddImageLayer: (String) -> Unit,
    onAddVideoLayer: (String) -> Unit,
    onAddClockLayer: (String) -> Unit,
    onAddTimerLayer: (String) -> Unit,
    onAddViewersLayer: (String) -> Unit,
    onAddStatusLayer: (String) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onMoveLayerToIndex: (String, String, Int) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onInspectLayer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    var draggingId by remember { mutableStateOf<String?>(null) }
    val ordered = remember(scene) { LayerManagerPolicy.displayOrder(scene.layers) }
    val atCap = scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("layer_manager"),
        containerColor = p.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.compactSpace).padding(bottom = 24.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "LAYERS — TOP IS FRONT",
                    color = p.muted,
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close layer manager",
                    onClick = onDismiss
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                ClayButton(
                    label = "ADD VIEWERS",
                    onClick = { onAddViewersLayer(scene.id) },
                    enabled = !atCap,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "ADD STATUS",
                    onClick = { onAddStatusLayer(scene.id) },
                    enabled = !atCap,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            if (atCap) {
                Text(
                    text = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene). Remove a layer to add another.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            if (ordered.isEmpty()) {
                Text(
                    text = "No layers yet. Add a text layer to start composing.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.compactSpace),
                userScrollEnabled = draggingId == null
            ) {
                itemsIndexed(ordered, key = { _, layer -> layer.id }) { displayIndex, layer ->
                    ManagerRow(
                        sceneId = scene.id,
                        layer = layer,
                        displayIndex = displayIndex,
                        size = ordered.size,
                        selected = layer.id == selectedLayerId,
                        dragging = draggingId == layer.id,
                        onDragState = { id -> draggingId = id },
                        onSelectLayer = onSelectLayer,
                        onRemoveLayer = onRemoveLayer,
                        onMoveLayer = onMoveLayer,
                        onMoveLayerToIndex = onMoveLayerToIndex,
                        onMoveLayerToEdge = onMoveLayerToEdge,
                        onDuplicateLayer = onDuplicateLayer,
                        onToggleLayerLock = onToggleLayerLock,
                        onToggleLayer = onToggleLayer,
                        onInspectLayer = onInspectLayer
                    )
                }
            }
        }
    }
}

@Composable
private fun ManagerRow(
    sceneId: String,
    layer: StreamSceneLayer,
    displayIndex: Int,
    size: Int,
    selected: Boolean,
    dragging: Boolean,
    onDragState: (String?) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onMoveLayer: (String, String, Boolean) -> Unit,
    onMoveLayerToIndex: (String, String, Int) -> Unit,
    onMoveLayerToEdge: (String, String, Boolean) -> Unit,
    onDuplicateLayer: (String, String) -> Unit,
    onToggleLayerLock: (String, String) -> Unit,
    onToggleLayer: (String, String) -> Unit,
    onInspectLayer: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    val density = LocalDensity.current
    var rowHeightPx by remember(layer.id) { mutableStateOf(0) }
    var dragOffset by remember(layer.id) { mutableStateOf(0f) }
    // The reorder gesture must NOT key on displayIndex: every
    // dispatch reorders the list, which would restart (cancel) the
    // gesture mid-drag. The anchor is read once at drag start.
    val indexNow by rememberUpdatedState(displayIndex)
    val sizeNow by rememberUpdatedState(size)
    val cardShape = RoundedCornerShape(22.compactCorner)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowHeightPx = it.height }
            .graphicsLayer { translationY = dragOffset }
            .zIndex(if (dragging) 1f else 0f)
            .clip(cardShape)
            .then(clayInsetModifier(cardShape, rim = false))
            .then(
                if (selected) Modifier.border(2.dp, p.accent, cardShape)
                else Modifier
            )
            .clickable { onSelectLayer(layer.id) }
            .padding(12.compactSpace),
        verticalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
        ) {
            DragHandle(
                layerId = layer.id,
                fallbackPx = with(density) { 72.dp.roundToPx() },
                rowHeightPx = { rowHeightPx },
                onDragState = onDragState,
                onOffset = { dragOffset = it },
                startAnchor = { indexNow },
                dispatch = { target ->
                    onMoveLayerToIndex(sceneId, layer.id, target.coerceIn(0, sizeNow - 1))
                }
            )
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
                    text = LayerManagerPolicy.layerTitle(layer),
                    color = if (layer.enabled) p.text else p.muted,
                    fontSize = 13.compactSp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "z${layer.zOrder} • ${LayerManagerPolicy.kindTag(layer.kind)}" +
                        LayerManagerPolicy.statusSuffix(layer),
                    color = p.muted,
                    fontSize = 10.compactSp
                )
            }
            if (LayerManagerPolicy.canMoveTowardFront(displayIndex)) {
                ClayIconButton(
                    icon = Icons.Rounded.ArrowUpward,
                    contentDescription = "Move toward front",
                    onClick = { onMoveLayer(sceneId, layer.id, true) }
                )
            }
            if (LayerManagerPolicy.canMoveTowardBack(displayIndex, size)) {
                ClayIconButton(
                    icon = Icons.Rounded.ArrowDownward,
                    contentDescription = "Move toward back",
                    onClick = { onMoveLayer(sceneId, layer.id, false) }
                )
            }
        }
        if (selected) {
            // K5 organize row: duplicate + jump to front/back (the
            // steppers in the header move one step; the handle
            // drags anywhere). R8: EDIT opens the inspector above
            // the manager.
            Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                ClayButton(
                    label = "EDIT",
                    onClick = { onInspectLayer(layer.id) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Filled,
                    icon = Icons.Rounded.Edit
                )
                ClayButton(
                    label = "DUPLICATE",
                    onClick = { onDuplicateLayer(sceneId, layer.id) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.ContentCopy
                )
                ClayIconButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Remove layer",
                    onClick = { onRemoveLayer(sceneId, layer.id) }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                ClayButton(
                    label = "TO FRONT",
                    onClick = { onMoveLayerToEdge(sceneId, layer.id, true) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised
                )
                ClayButton(
                    label = "TO BACK",
                    onClick = { onMoveLayerToEdge(sceneId, layer.id, false) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised
                )
            }
        }
    }
}

/**
 * Drag handle: vertical drags reorder through
 * [onMoveLayerToIndex] (one display index per row height of
 * travel, clamped to the list); the row follows the finger while
 * the sheet list locks scrolling. Dispatches are idempotent —
 * repeats of the last-sent target are skipped so a held finger
 * never spams the funnel.
 */
@Composable
private fun DragHandle(
    layerId: String,
    fallbackPx: Int,
    rowHeightPx: () -> Int,
    onDragState: (String?) -> Unit,
    onOffset: (Float) -> Unit,
    startAnchor: () -> Int,
    dispatch: (Int) -> Unit
) {
    val p = LocalMgsPalette.current
    Icon(
        imageVector = Icons.Rounded.DragHandle,
        contentDescription = "Reorder layer",
        tint = p.muted,
        modifier = Modifier.pointerInput(layerId) {
            // Block-owned stroke state: survives recomposition for
            // the whole drag, resets every drag — exactly the
            // pointerInput-block lifetime. (Keyed on the stable
            // layer id only: display-index keys would restart and
            // cancel the gesture on the first dispatch.)
            var anchor = 0
            var accumulated = 0f
            var lastSent = -1
            detectVerticalDragGestures(
                onDragStart = {
                    anchor = startAnchor()
                    accumulated = 0f
                    lastSent = anchor
                    onDragState(layerId)
                },
                onDragEnd = {
                    onDragState(null)
                    onOffset(0f)
                },
                onDragCancel = {
                    onDragState(null)
                    onOffset(0f)
                },
                onVerticalDrag = { _, dragAmount ->
                    accumulated += dragAmount
                    val threshold = rowHeightPx().coerceAtLeast(fallbackPx).toFloat()
                    val want = anchor + (accumulated / threshold).roundToInt()
                    if (want != lastSent) {
                        lastSent = want
                        dispatch(want)
                    }
                    onOffset(accumulated)
                }
            )
        }
    )
}
