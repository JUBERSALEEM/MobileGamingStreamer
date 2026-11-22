package com.jubersaleem.mobilegamingstreamer.studio.layers

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayOptionGroup
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.BORDER_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.MAX_TEXT_LAYER_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.SHADOW_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.TEXT_COLOR_DEFAULT
import kotlin.math.roundToInt
@Composable
fun LayerRowPanel(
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
