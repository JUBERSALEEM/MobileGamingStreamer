package com.jubersaleem.mobilegamingstreamer.studio.home

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayLayerInput
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBoxes
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.studio.canvas.rememberMeasuredSceneInputs
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier

/**
 * R2 schematic scene thumbnail: genuine layout data (the shared
 * measure helper + [ScenePreviewBoxes], the same pure core the
 * canvas and the GL renderer derive from), drawn as kind-colored
 * outlines — never fake content. Unrenderable scenes (resolve
 * failure) and empty scenes show the neutral backdrop; the card's
 * layer-count line says what is actually there.
 */
@Composable
fun MiniScenePreview(scene: StreamScene, modifier: Modifier = Modifier) {
    val p = LocalMgsPalette.current
    val inputs = rememberMeasuredSceneInputs(scene)
    val boxes = remember(inputs) {
        ScenePreviewBoxes.layout(
            inputs.refWidthPx, inputs.refHeightPx,
            inputs.entries.map { SceneOverlayLayerInput(it.first, it.second) },
            0L
        )
    }
    val kindById = remember(inputs) {
        inputs.entries.associate { it.first.id to it.first.kind }
    }
    val portrait = scene.orientation == SceneDesignOrientation.PORTRAIT
    Canvas(
        modifier = modifier
            .aspectRatio(if (portrait) 9f / 16f else 16f / 9f)
            .then(clayInsetModifier(RoundedCornerShape(14.compactCorner), rim = false))
    ) {
        // Schematic region only, never advertised as a live capture.
        val region = com.jubersaleem.mobilegamingstreamer.scene.SceneScreenLayoutResolver.slotBounds(
            scene.screenLayout, inputs.refWidthPx, inputs.refHeightPx)
        drawRect(p.primary.copy(alpha = 0.16f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, region.top.toFloat() / inputs.refHeightPx * size.height),
            size = androidx.compose.ui.geometry.Size(size.width, region.height.toFloat() / inputs.refHeightPx * size.height))
        if (portrait) for (third in 1..2) drawLine(p.muted.copy(alpha = 0.4f),
            androidx.compose.ui.geometry.Offset(0f, size.height * third / 3f),
            androidx.compose.ui.geometry.Offset(size.width, size.height * third / 3f))
        if (boxes == null) return@Canvas
        for (box in boxes) {
            val base = when (kindById[box.id]) {
                SceneLayerKind.IMAGE, SceneLayerKind.VIDEO -> p.accent
                SceneLayerKind.CLOCK, SceneLayerKind.TIMER,
                SceneLayerKind.VIEWERS, SceneLayerKind.STATUS -> p.success
                else -> p.primary
            }
            val alpha = (box.drawAlpha * (if (box.enabled) 1f else 0.35f)).coerceIn(0f, 1f)
            val q = box.quad
            if (q.size < 8) continue
            // Quad corner order is BL/BR/TL/TR; loop TL→TR→BR→BL.
            val path = Path().apply {
                moveTo(q[4] * size.width, q[5] * size.height)
                lineTo(q[6] * size.width, q[7] * size.height)
                lineTo(q[2] * size.width, q[3] * size.height)
                lineTo(q[0] * size.width, q[1] * size.height)
                close()
            }
            drawPath(path, base.copy(alpha = alpha * 0.35f))
            drawPath(path, base.copy(alpha = alpha), style = Stroke(width = 2.dp.toPx()))
        }
    }
}
