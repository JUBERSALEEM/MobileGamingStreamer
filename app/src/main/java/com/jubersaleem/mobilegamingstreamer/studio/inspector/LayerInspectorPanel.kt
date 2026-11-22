package com.jubersaleem.mobilegamingstreamer.studio.inspector

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvas
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvasFrame
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlaySpec
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayStack
import com.jubersaleem.mobilegamingstreamer.scene.SceneSizePx
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransformResolve
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import com.jubersaleem.mobilegamingstreamer.studio.components.LayerSlider
import kotlin.math.roundToInt
@Composable
internal fun LayerInspectorPanel(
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
        Text(
            text = "Content, style and effects live in the expanded layer row below.",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}

