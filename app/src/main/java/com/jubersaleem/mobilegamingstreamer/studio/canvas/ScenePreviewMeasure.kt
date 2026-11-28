package com.jubersaleem.mobilegamingstreamer.studio.canvas

import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.jubersaleem.mobilegamingstreamer.scene.SceneCanvasProfile
import com.jubersaleem.mobilegamingstreamer.scene.SceneClockWidgets
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLayer
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLoader
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerStyle
import com.jubersaleem.mobilegamingstreamer.scene.SceneLiveWidgets
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlaySpec
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneSizePx
import com.jubersaleem.mobilegamingstreamer.scene.SceneTextLayerLayout
import com.jubersaleem.mobilegamingstreamer.scene.SceneVideoProbe
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene

/**
 * R3 shared scene measuring: the editor canvas, the interim
 * inspector context, and the home thumbnails all measure from this
 * one helper, so no screen can drift from the renderer rules. Moved
 * verbatim from the old page's canvas block: images/video measure
 * from probed display dims (rotation applied) with the same FIT/
 * FILL math, text/widgets measure with the shared `Paint`, styling
 * applies through [SceneLayerStyle]. Unmeasurable layers are
 * dropped (never rendered, never streamed).
 */
internal data class MeasuredSceneInputs(
    /** (spec, styled size, draw text) per measurable layer. */
    val entries: List<Triple<SceneOverlaySpec, SceneSizePx, String>>,
    val refWidthPx: Int,
    val refHeightPx: Int,
    val textSizePx: Float
)

@Composable
internal fun rememberMeasuredSceneInputs(scene: StreamScene): MeasuredSceneInputs {
    val previewContext = LocalContext.current
    val previewResolver = previewContext.contentResolver
    val measurePaint = remember { Paint().apply { isAntiAlias = true } }
    val refCanvas = remember(scene.orientation) { SceneCanvasProfile.referenceCanvas(scene.orientation) }
    val refWidthPx = refCanvas.widthPx
    val refHeightPx = refCanvas.heightPx
    val textSize = SceneTextLayerLayout.textSizePxFor(refHeightPx).toFloat()
    val entries = remember(scene) {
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
                    SceneLayerKind.VIEWERS -> SceneLiveWidgets.VIEWERS_WORST_CASE
                    SceneLayerKind.STATUS -> SceneLiveWidgets.STATUS_WORST_CASE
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
    return remember(entries, refWidthPx, refHeightPx, textSize) {
        MeasuredSceneInputs(entries, refWidthPx, refHeightPx, textSize)
    }
}
