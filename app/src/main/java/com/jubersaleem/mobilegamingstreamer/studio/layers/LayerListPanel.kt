package com.jubersaleem.mobilegamingstreamer.studio.layers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STATIC_OVERLAY_LAYERS
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
@Composable
fun LayerListPanel(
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
            LayerRowPanel(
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

