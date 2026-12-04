package com.jubersaleem.mobilegamingstreamer.studio.inspector

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayOptionGroup
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.BORDER_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy
import com.jubersaleem.mobilegamingstreamer.scene.LayerManagerPolicy
import com.jubersaleem.mobilegamingstreamer.scene.MAX_TEXT_LAYER_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.SHADOW_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimEasing
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimPreset
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimRepeat
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvas
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvasFrame
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLoader
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlaySpec
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayStack
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneSizePx
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransformResolve
import com.jubersaleem.mobilegamingstreamer.scene.SceneVideoProbe
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.TEXT_COLOR_DEFAULT
import com.jubersaleem.mobilegamingstreamer.studio.components.LayerSlider
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MAX_MARGIN_UI_PX
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MAX_MAX_WIDTH_UI_PX
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MIN_MAX_WIDTH_UI_PX
import com.jubersaleem.mobilegamingstreamer.studio.live.animEasingLabels
import com.jubersaleem.mobilegamingstreamer.studio.live.animPresetLabels
import kotlin.math.roundToInt

/**
 * R8 unified Layer Inspector: the old inline geometry panel plus
 * the row detail controls (deleted in R6) reunited as a bottom
 * sheet over the shared [InspectorPolicy] core. Sections:
 * GEOMETRY (numeric frame + scale/rotation + FIT/FILL/FULL),
 * CONTENT (kind-specific), SOURCE (link/unlink/override),
 * STYLE (position, opacity, colors), ANIMATION.
 *
 * Lock gates the GEOMETRY section only (K5): a locked layer
 * still shows identity and every other section stays editable,
 * matching the old rows (which never gated content/style).
 * Every write is absolute through the existing activity funnels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LayerInspectorSheet(
    sceneId: String,
    layer: StreamSceneLayer,
    spec: SceneOverlaySpec,
    measuredPx: SceneSizePx,
    refWidthPx: Int,
    refHeightPx: Int,
    orientationLabel: String,
    sourceName: String?,
    linkedSource: StreamSceneSource?,
    sourceRefCount: Int,
    linkCandidates: List<StreamSceneSource>,
    onLinkSource: (String, String, String) -> Unit,
    onUnlinkSource: (String, String) -> Unit,
    onClearOverride: (String, String) -> Unit,
    onRemoveLayer: (String, String) -> Unit,
    onReplaceImageLayer: (String, String) -> Unit,
    sceneLive: Boolean,
    videoPaused: Boolean,
    onReplaceVideoLayer: (String, String) -> Unit,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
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
    onCaptureTheme: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("layer_inspector"),
        containerColor = p.surface
    ) {
        LazyColumn(
            modifier = Modifier.padding(horizontal = 16.compactSpace).padding(bottom = 24.compactSpace),
            verticalArrangement = Arrangement.spacedBy(14.compactSpace)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "INSPECTOR",
                        color = p.muted,
                        fontSize = 9.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp,
                        modifier = Modifier.weight(1f)
                    )
                    ClayIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close layer inspector",
                        onClick = onDismiss
                    )
                }
            }
            item {
                Text(
                    text = LayerManagerPolicy.layerTitle(layer) + " • " + layer.id,
                    color = p.text,
                    fontSize = 13.compactSp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            item {
                Text(
                    text = if (sourceName == null) "Standalone placement (content stored on the layer)"
                    else "Source: $sourceName (edits here move only this placement)",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            item {
                GeometrySection(
                    sceneId = sceneId,
                    layer = layer,
                    spec = spec,
                    measuredPx = measuredPx,
                    refWidthPx = refWidthPx,
                    refHeightPx = refHeightPx,
                    orientationLabel = orientationLabel,
                    onUpdateLayerTransform = onUpdateLayerTransform
                )
            }
            item {
                ContentSection(
                    sceneId = sceneId,
                    layer = layer,
                    linkedSource = linkedSource,
                    sceneLive = sceneLive,
                    videoPaused = videoPaused,
                    onReplaceImageLayer = onReplaceImageLayer,
                    onReplaceVideoLayer = onReplaceVideoLayer,
                    onLayerText = onLayerText,
                    onLayerScaleMode = onLayerScaleMode
                )
            }
            item {
                SourceSection(
                    sceneId = sceneId,
                    layer = layer,
                    linkedSource = linkedSource,
                    sourceRefCount = sourceRefCount,
                    linkCandidates = linkCandidates,
                    onLinkSource = onLinkSource,
                    onUnlinkSource = onUnlinkSource,
                    onClearOverride = onClearOverride
                )
            }
            item {
                StyleSection(
                    sceneId = sceneId,
                    layer = layer,
                    onLayerAnchor = onLayerAnchor,
                    onLayerMargin = onLayerMargin,
                    onLayerMaxWidth = onLayerMaxWidth,
                    onLayerAlpha = onLayerAlpha,
                    onLayerTextColor = onLayerTextColor,
                    onLayerBackground = onLayerBackground,
                    onLayerBorderWidth = onLayerBorderWidth,
                    onLayerBorderColor = onLayerBorderColor,
                    onLayerCornerRadius = onLayerCornerRadius,
                    onLayerShadowOffset = onLayerShadowOffset,
                    onLayerShadowColor = onLayerShadowColor,
                    onCaptureTheme = onCaptureTheme
                )
            }
            item {
                AnimationSection(
                    animation = layer.animation,
                    onChange = { onLayerAnimation(sceneId, layer.id, it) }
                )
            }
            item {
                ClayButton(
                    label = "DELETE LAYER",
                    onClick = { onRemoveLayer(sceneId, layer.id) },
                    modifier = Modifier.fillMaxWidth(),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Delete
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val p = LocalMgsPalette.current
    Text(
        text = text,
        color = p.muted,
        fontSize = 9.compactSp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.1.sp
    )
}

/**
 * GEOMETRY section: the old inline panel transplanted — numeric
 * frame (aspect-locked), scale/rotation sliders, FIT/FILL/FULL,
 * apply/reset. Locked layers show the gate note instead.
 */
@Composable
private fun GeometrySection(
    sceneId: String,
    layer: StreamSceneLayer,
    spec: SceneOverlaySpec,
    measuredPx: SceneSizePx,
    refWidthPx: Int,
    refHeightPx: Int,
    orientationLabel: String,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit
) {
    val p = LocalMgsPalette.current
    val canvas = remember(refWidthPx, refHeightPx) { SceneCanvas(refWidthPx, refHeightPx) }
    val anchorRect = remember(canvas, measuredPx, spec) {
        SceneOverlayStack.placeRect(canvas, measuredPx, spec)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        SectionLabel("GEOMETRY")
        // K5: locked layers show identity only — geometry edits stay
        // rejected (unlock in the Layer Manager).
        if (layer.locked) {
            Text(
                text = "Locked — unlock in the Layer Manager to edit geometry.",
                color = p.warning,
                fontSize = 11.compactSp
            )
            return@Column
        }
        if (anchorRect == null) {
            Text(
                text = "Placement invalid — anchor geometry unavailable.",
                color = p.warning,
                fontSize = 11.compactSp
            )
            return@Column
        }
        Text(
            text = "Pixels on $refWidthPx × $refHeightPx $orientationLabel canvas" +
                " • X/Y = frame center • aspect locked",
            color = p.muted,
            fontSize = 10.compactSp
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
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
        // R5 frame actions: absolute transforms via the shared
        // SceneCanvasFrame core (aspect always preserved; FULL also
        // straightens rotation). Same write funnel as drags.
        ClayButtonRow {
            ClayButton(
                label = "FIT",
                onClick = {
                    onUpdateLayerTransform(
                        sceneId, layer.id,
                        SceneCanvasFrame.transformForFit(
                            anchorRect, layer.transform, refWidthPx, refHeightPx
                        )
                    )
                },
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
            ClayButton(
                label = "FILL",
                onClick = {
                    onUpdateLayerTransform(
                        sceneId, layer.id,
                        SceneCanvasFrame.transformForFill(
                            anchorRect, layer.transform, refWidthPx, refHeightPx
                        )
                    )
                },
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
            ClayButton(
                label = "FULL",
                onClick = {
                    onUpdateLayerTransform(
                        sceneId, layer.id,
                        SceneCanvasFrame.transformForFullCanvas(
                            anchorRect, layer.transform, refWidthPx, refHeightPx
                        )
                    )
                },
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
        }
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
    }
}

/**
 * CONTENT section: kind-specific body resurrected from the old
 * rows — text field, image thumbnail + FIT/FILL, video card, or
 * the static clock/timer note.
 */
@Composable
private fun ContentSection(
    sceneId: String,
    layer: StreamSceneLayer,
    linkedSource: StreamSceneSource?,
    sceneLive: Boolean,
    videoPaused: Boolean,
    onReplaceImageLayer: (String, String) -> Unit,
    onReplaceVideoLayer: (String, String) -> Unit,
    onLayerText: (String, String, String) -> Unit,
    onLayerScaleMode: (String, String, SceneScaleMode) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        SectionLabel("CONTENT")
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
                text = InspectorPolicy.staticNote(layer.kind) ?: "",
                color = p.muted,
                fontSize = 11.compactSp
            )
        } else {
            ClayTextField(
                value = layer.text,
                onValueChange = { onLayerText(sceneId, layer.id, it) },
                label = "Overlay text (max $MAX_TEXT_LAYER_CHARS chars)"
            )
            if (linkedSource != null && !linkedSource.implicit) {
                Text(
                    text = InspectorPolicy.sharedSourceNote(),
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
        }
    }
}

/**
 * SOURCE section: identity line, override row, unlink, and link
 * candidates — the K2 placement/source relationship for this
 * layer, resurrected from the old rows.
 */
@Composable
private fun SourceSection(
    sceneId: String,
    layer: StreamSceneLayer,
    linkedSource: StreamSceneSource?,
    sourceRefCount: Int,
    linkCandidates: List<StreamSceneSource>,
    onLinkSource: (String, String, String) -> Unit,
    onUnlinkSource: (String, String) -> Unit,
    onClearOverride: (String, String) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        SectionLabel("SOURCE")
        if (linkedSource != null) {
            Text(
                text = InspectorPolicy.sourceLine(linkedSource.name, linkedSource.implicit, sourceRefCount),
                color = p.muted,
                fontSize = 11.compactSp
            )
            if (InspectorPolicy.hasOverride(layer)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    Text(
                        text = InspectorPolicy.overrideNote(),
                        color = p.muted,
                        fontSize = 11.compactSp,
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
                text = InspectorPolicy.missingSourceLine(),
                color = p.muted,
                fontSize = 11.compactSp
            )
            ClayButton(
                label = "UNLINK (KEEP CONTENT)",
                onClick = { onUnlinkSource(sceneId, layer.id) },
                style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Close
            )
        } else {
            Text(
                text = "Standalone — content lives on this layer only.",
                color = p.muted,
                fontSize = 11.compactSp
            )
        }
        if (linkCandidates.isNotEmpty()) {
            Text(
                text = "LINK TO SHARED SOURCE:",
                color = p.muted,
                fontSize = 9.compactSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp
            )
            linkCandidates.forEach { candidate ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    Text(
                        text = candidate.name + if (candidate.implicit) " (auto)" else "",
                        color = p.text,
                        fontSize = 13.compactSp,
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
    }
}

/**
 * STYLE section: position, opacity, and the color chrome —
 * resurrected from the old rows. Display values route through
 * the tested [InspectorPolicy] clamps (stored layers may carry
 * codec-valid values outside the UI ranges).
 */
@Composable
private fun StyleSection(
    sceneId: String,
    layer: StreamSceneLayer,
    onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit,
    onLayerMargin: (String, String, Int) -> Unit,
    onLayerMaxWidth: (String, String, Int) -> Unit,
    onLayerAlpha: (String, String, Float) -> Unit,
    onLayerTextColor: (String, String, Int) -> Unit,
    onLayerBackground: (String, String, Int?) -> Unit,
    onLayerBorderWidth: (String, String, Int) -> Unit,
    onLayerBorderColor: (String, String, Int) -> Unit,
    onLayerCornerRadius: (String, String, Int) -> Unit,
    onLayerShadowOffset: (String, String, Int) -> Unit,
    onLayerShadowColor: (String, String, Int) -> Unit,
    onCaptureTheme: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        SectionLabel("STYLE")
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
            value = InspectorPolicy.displayMargin(layer.marginPx),
            range = 0f..SCENE_LAYER_MAX_MARGIN_UI_PX.toFloat(),
            steps = 31,
            onChange = { onLayerMargin(sceneId, layer.id, it.roundToInt()) }
        )
        LayerSlider(
            label = "Maximum width",
            valueLabel = "${layer.maxWidthPx} px",
            value = InspectorPolicy.displayMaxWidth(layer.maxWidthPx),
            range = SCENE_LAYER_MIN_MAX_WIDTH_UI_PX.toFloat()..
                SCENE_LAYER_MAX_MAX_WIDTH_UI_PX.toFloat(),
            steps = 31,
            onChange = { onLayerMaxWidth(sceneId, layer.id, it.roundToInt()) }
        )
        LayerSlider(
            label = "Opacity",
            valueLabel = "${(layer.alpha * 100f).roundToInt()}%",
            value = InspectorPolicy.displayAlpha(layer.alpha),
            range = 0f..1f,
            steps = 19,
            onChange = { onLayerAlpha(sceneId, layer.id, it) }
        )
        if (InspectorPolicy.showsTextColor(layer.kind)) {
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
            value = InspectorPolicy.displayBorder(layer.borderWidthPx),
            range = 0f..InspectorPolicy.BORDER_MAX_PX.toFloat(),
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
            value = InspectorPolicy.displayRadius(layer.cornerRadiusPx),
            range = 0f..InspectorPolicy.RADIUS_MAX_PX.toFloat(),
            steps = 15,
            onChange = { onLayerCornerRadius(sceneId, layer.id, it.roundToInt()) }
        )
        LayerSlider(
            label = "Shadow offset",
            valueLabel = "${layer.shadowOffsetPx} px",
            value = InspectorPolicy.displayShadow(layer.shadowOffsetPx),
            range = 0f..InspectorPolicy.SHADOW_MAX_PX.toFloat(),
            steps = 15,
            onChange = { onLayerShadowOffset(sceneId, layer.id, it.roundToInt()) }
        )
        StyleSwatchRow(
            title = "Shadow color",
            options = shadowColorSwatches,
            selected = layer.shadowColor,
            onSelect = { onLayerShadowColor(sceneId, layer.id, it ?: SHADOW_COLOR_DEFAULT) }
        )
        // K7: snapshot this layer's style as a reusable theme
        // (the layer keeps its style — capture copies).
        ClayButton(
            label = "SAVE STYLE AS THEME",
            onClick = { onCaptureTheme(sceneId, layer.id) },
            modifier = Modifier.fillMaxWidth(),
            style = ClayButtonStyle.Raised
        )
    }
}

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

@Composable
private fun StyleSwatchRow(
    title: String,
    options: List<Int?>,
    selected: Int?,
    onSelect: (Int?) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
        Text(
            text = title.uppercase(),
            color = p.muted,
            fontSize = 9.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
            options.forEach { color ->
                val isSelected = color == selected
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.compactCorner))
                        .then(
                            if (color == null) Modifier.background(p.warning.copy(alpha = 0.14f))
                            else Modifier.background(Color(color))
                        )
                        .border(
                            if (isSelected) 2.dp else 1.dp,
                            if (isSelected) p.text else p.clayEdge.copy(alpha = 0.6f),
                            RoundedCornerShape(10.compactCorner)
                        )
                        .clickable { onSelect(color) },
                    contentAlignment = Alignment.Center
                ) {
                    if (color == null) {
                        Text(
                            text = "None",
                            color = p.muted,
                            fontSize = 8.compactSp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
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
        horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
    ) {
        Text(text = "Scale", color = p.muted, fontSize = 11.compactSp, fontWeight = FontWeight.SemiBold)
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
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        Text(text = assetLine, color = p.muted, fontSize = 11.compactSp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = "Image layer thumbnail",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.compactCorner))
                        .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.compactCorner))
                )
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.compactCorner))
                        .background(p.warning.copy(alpha = 0.14f))
                        .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.compactCorner))
                        .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Image unavailable",
                        color = p.text,
                        fontSize = 11.compactSp,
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
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        Text(text = badge, color = p.muted, fontSize = 11.compactSp, fontWeight = FontWeight.SemiBold)
        Text(text = assetLine, color = p.muted, fontSize = 11.compactSp)
        Text(
            text = "Poster preview — motion plays in the live stream.",
            color = p.muted,
            fontSize = 11.compactSp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = "Video poster frame",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.compactCorner))
                        .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.compactCorner))
                )
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.compactCorner))
                        .background(p.warning.copy(alpha = 0.14f))
                        .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.compactCorner))
                        .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (videoUri == null) "No video" else "Video unavailable",
                        color = p.text,
                        fontSize = 11.compactSp,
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
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        // 20 presets never fit the single-row ClayOptionGroup: a
        // wrapping row of clay buttons instead (selected = Filled).
        Text(
            text = "ANIMATION",
            color = p.muted,
            fontSize = 9.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.compactSpace),
            verticalArrangement = Arrangement.spacedBy(6.compactSpace)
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
