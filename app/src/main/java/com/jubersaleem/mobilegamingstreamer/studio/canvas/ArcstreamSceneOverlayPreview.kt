package com.jubersaleem.mobilegamingstreamer.studio.canvas

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalViewConfiguration
import com.jubersaleem.mobilegamingstreamer.ArcstreamAction
import com.jubersaleem.mobilegamingstreamer.ArcstreamSwitch
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.ArcstreamDesign
import com.jubersaleem.mobilegamingstreamer.scene.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZoneId
import kotlin.math.ceil

data class ArcstreamLayerFrame(val left: Int, val top: Int, val right: Int, val bottom: Int, val canvasWidth: Int, val canvasHeight: Int)

/** Overlay preview only: never pretends that a static editor is showing captured gameplay. */
@Composable
fun ArcstreamSceneOverlayPreview(scene: StreamScene, sessionWallStart: Long, selectedId: String? = null, onTransform: ((String, SceneLayerTransform) -> Unit)? = null, onFrames: ((Map<String, ArcstreamLayerFrame>) -> Unit)? = null, onSelect: (String?) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val media = remember(scene.layers) { scene.layers.filter { it.kind == SceneLayerKind.IMAGE || it.kind == SceneLayerKind.VIDEO }.associate { it.id to it.imageUri } }
    var images by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(media) {
        images = withContext(Dispatchers.IO) {
            media.mapNotNull { (id, uri) ->
                val bitmap = try {
                    resolver.loadThumbnail(android.net.Uri.parse(uri), android.util.Size(512,512), null)
                } catch (_: Exception) { null }
                bitmap?.let { id to it }
            }.toMap()
        }
    }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val hasDynamicWidgets = scene.layers.any { it.kind in setOf(SceneLayerKind.CLOCK, SceneLayerKind.TIMER, SceneLayerKind.VIEWERS, SceneLayerKind.STATUS) }
    LaunchedEffect(scene.id, hasDynamicWidgets) { if (hasDynamicWidgets) while (true) { now = System.currentTimeMillis(); delay(1_000L) } }
    val reference = SceneCanvasProfile.referenceCanvas(scene.orientation)
    val textSize = SceneTextLayerLayout.textSizePxFor(reference.heightPx).toFloat()
    val paint = remember(textSize) { Paint(Paint.ANTI_ALIAS_FLAG).apply { this.textSize = textSize } }
    val measured = remember(scene, images, reference) {
        scene.layers.mapNotNull { layer ->
            val spec = layer.toOverlaySpec() ?: return@mapNotNull null
            val sample = when (layer.kind) {
                SceneLayerKind.CLOCK -> SceneClockWidgets.WALL_CLOCK_WORST_CASE
                SceneLayerKind.TIMER -> SceneClockWidgets.TIMER_WORST_CASE
                SceneLayerKind.VIEWERS -> SceneLiveWidgets.VIEWERS_WORST_CASE
                SceneLayerKind.STATUS -> SceneLiveWidgets.STATUS_WORST_CASE
                else -> layer.text
            }
            val bitmap = images[layer.id]
            val contentSize = if (bitmap != null) SceneSizePx(bitmap.width,bitmap.height)
                else if (layer.kind == SceneLayerKind.IMAGE || layer.kind == SceneLayerKind.VIDEO) SceneSizePx(160,90)
                else SceneSizePx(ceil(paint.measureText(sample)).toInt().coerceAtLeast(1), ceil(paint.fontSpacing).toInt().coerceAtLeast(1))
            val size = SceneLayerStyle.styledSize(contentSize,layer.borderWidthPx,layer.shadowOffsetPx) ?: return@mapNotNull null
            SceneOverlayLayerInput(spec,size)
        }
    }
    val frames = remember(measured, reference) {
        measured.mapNotNull { input ->
            SceneOverlayStack.placeRect(SceneCanvas(reference.widthPx, reference.heightPx), input.measuredPx, input.spec)?.let { rect ->
                input.spec.id to ArcstreamLayerFrame(rect.left, rect.top, rect.right, rect.bottom, reference.widthPx, reference.heightPx)
            }
        }.toMap()
    }
    SideEffect { onFrames?.invoke(frames) }
    // Key is geometry/media, not the one-second widget clock.
    val imageById = remember(measured, images) { images }
    val hasAnimation = scene.layers.any { it.enabled && it.animation != null }
    var animationElapsed by remember(scene.id) { mutableStateOf(0L) }
    LaunchedEffect(scene.id, hasAnimation) {
        if (hasAnimation) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { animationElapsed = (it - start) / 1_000_000L }
        } else animationElapsed = 0L
    }
    val boxes = remember(measured, reference, animationElapsed) { ScenePreviewBoxes.layout(reference.widthPx,reference.heightPx,measured,animationElapsed) }
    val boxesState = rememberUpdatedState(boxes)
    val latestBoxes by boxesState
    val viewport = remember(scene.id, reference) { mutableStateOf(SceneEditorViewport.default(reference.widthPx, reference.heightPx)) }
    val guides = remember(scene.id) { mutableStateOf(SceneSnapGuides.EMPTY) }
    var snap by remember { mutableStateOf(true) }
    val snapState = rememberUpdatedState(snap)
    val layerState = rememberUpdatedState(scene.layers)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val layers = remember(scene) { scene.layers.associateBy { it.id } }
    Text("Overlay preview — no game capture; video uses a poster.", color = ArcstreamDesign.muted)
    if (onTransform != null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Alignment snapping", modifier = Modifier.weight(1f), color = ArcstreamDesign.text)
            ArcstreamSwitch(snap, true, "Alignment snapping") { snap = !snap }
            ArcstreamAction("Reset view", onClick = { viewport.value = SceneEditorViewport.default(reference.widthPx, reference.heightPx) })
        }
        com.jubersaleem.mobilegamingstreamer.ArcstreamDisclosure("Canvas gesture help") {
            Text("Tap a layer to inspect. Drag a layer to move it; drag empty space to pan. Pinch to zoom the editor. Selected corner handles resize; the top handle rotates.", color = ArcstreamDesign.muted)
        }
    }
    val gestures = if (onTransform != null) Modifier.canvasGestures(scene.id, boxesState, layerState, viewport, selectedId,
        reference.widthPx, reference.heightPx, touchSlop, snapState, guides,
        { _, id, transform -> onTransform(id, transform.clamped()) }, onSelect)
    else Modifier.pointerInput(scene.id) {
        detectTapGestures { point ->
            val picks = latestBoxes.orEmpty().filter { it.enabled }.map { box -> ScenePickQuad(box.id, box.quad.mapIndexed { i,v -> v * if(i % 2 == 0) size.width else size.height }.toFloatArray()) }
            onSelect(SceneTransformResolve.pickTopmost(picks, point.x, point.y))
        }
    }
    val aspect = reference.widthPx.toFloat() / reference.heightPx
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Canvas(Modifier.testTag("scene_overlay_canvas").widthIn(max = (if(onTransform != null) 420.dp else 240.dp) * aspect)
        .fillMaxWidth().aspectRatio(aspect).clipToBounds().background(Color(0xFF15283E)).then(gestures)) {
        val canvas = drawContext.canvas.nativeCanvas
        boxes.orEmpty().filter { it.enabled }.forEach { box ->
            val layer = layers[box.id] ?: return@forEach
            val input = measured.firstOrNull { it.spec.id == box.id } ?: return@forEach
            val w = input.measuredPx.widthPx.toFloat(); val h = input.measuredPx.heightPx.toFloat()
            // ScenePreviewBox quad order is bottom-left, bottom-right, top-left, top-right.
            val vp = viewport.value
            val target = box.quad.mapIndexed { index, v ->
                if (index % 2 == 0) vp.toScreenX(v * reference.widthPx, size.width, reference.widthPx.toFloat())
                else vp.toScreenY(v * reference.heightPx, size.height, reference.heightPx.toFloat())
            }.toFloatArray()
            val matrix = Matrix().apply { setPolyToPoly(floatArrayOf(0f,h,w,h,0f,0f,w,0f),0,target,0,4) }
            val saved = canvas.save()
            canvas.concat(matrix)
            val alpha = box.drawAlpha.coerceIn(0f,1f)
            fun color(argb: Int) {
                paint.color = argb
                paint.alpha = (android.graphics.Color.alpha(argb) * alpha).toInt()
                paint.style = Paint.Style.FILL
            }
            val border = layer.borderWidthPx.toFloat()
            val shadow = layer.shadowOffsetPx.toFloat()
            val body = RectF(0f, 0f, w - shadow, h - shadow)
            val radius = layer.cornerRadiusPx.toFloat().coerceAtMost(minOf(body.width(), body.height()) / 2f)
            if (shadow > 0f) {
                color(layer.shadowColor)
                canvas.drawRoundRect(RectF(shadow, shadow, w, h), radius, radius, paint)
            }
            layer.backgroundColor?.let { color(it); canvas.drawRoundRect(body, radius, radius, paint) }
            if (border > 0f) {
                color(layer.borderColor)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = border
                canvas.drawRoundRect(RectF(border/2, border/2, w-shadow-border/2, h-shadow-border/2), radius, radius, paint)
            }
            val bitmap = imageById[layer.id]
            if (bitmap != null) {
                val content = RectF(border, border, w-shadow-border, h-shadow-border)
                val crop = if(layer.scaleMode == SceneScaleMode.FILL) SceneImageLayer.fillCrop(bitmap.width, bitmap.height,
                    content.width().toInt().coerceAtLeast(1), content.height().toInt().coerceAtLeast(1)) else null
                color(android.graphics.Color.WHITE)
                canvas.drawBitmap(bitmap, crop?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) }, content, paint)
            }
            else {
                val label = when(layer.kind) {
                    SceneLayerKind.CLOCK -> SceneClockWidgets.formatWallClock(now, ZoneId.systemDefault())
                    SceneLayerKind.TIMER -> SceneClockWidgets.formatElapsed(0, if(sessionWallStart > 0) (now-sessionWallStart).coerceAtLeast(0) else 0)
                    SceneLayerKind.VIEWERS -> SceneLiveWidgets.renderViewers(WidgetMetricsBus.current)
                    SceneLayerKind.STATUS -> SceneLiveWidgets.renderStatus(WidgetMetricsBus.current)
                    SceneLayerKind.IMAGE, SceneLayerKind.VIDEO -> "Media unavailable"
                    else -> layer.text
                }
                color(layer.textColor)
                canvas.drawText(label,layer.borderWidthPx.toFloat(),layer.borderWidthPx - paint.fontMetrics.ascent,paint)
            }
            canvas.restoreToCount(saved)
            if (box.id == selectedId) {
                val path = android.graphics.Path().apply {
                    moveTo(target[0], target[1]); lineTo(target[2], target[3]); lineTo(target[6], target[7]); lineTo(target[4], target[5]); close()
                }
                val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.CYAN; style = Paint.Style.STROKE; strokeWidth = 2.dp.toPx() }
                canvas.drawPath(path, selectionPaint)
                if (!layer.locked && onTransform != null) {
                    selectionPaint.style = Paint.Style.FILL
                    val quadPx = box.quad.mapIndexed { i, v -> v * if(i % 2 == 0) reference.widthPx else reference.heightPx }.toFloatArray()
                    val handles = SceneInspector.handleLayout(quadPx)
                    for (i in 0..3) canvas.drawCircle(target[i*2], target[i*2+1], 6.dp.toPx(), selectionPaint)
                    val rx = vp.toScreenX(handles.rotateXPx, size.width, reference.widthPx.toFloat())
                    val ry = vp.toScreenY(handles.rotateYPx, size.height, reference.heightPx.toFloat())
                    canvas.drawLine(vp.toScreenX(handles.topCenterXPx, size.width, reference.widthPx.toFloat()), vp.toScreenY(handles.topCenterYPx, size.height, reference.heightPx.toFloat()), rx, ry, selectionPaint)
                    canvas.drawCircle(rx, ry, 7.dp.toPx(), selectionPaint)
                }
            }
        }
        val guidePaint = Paint().apply { color = android.graphics.Color.YELLOW; strokeWidth = 1.dp.toPx() }
        val vp = viewport.value
        guides.value.verticalX.forEach { x -> val sx = vp.toScreenX(x, size.width, reference.widthPx.toFloat()); canvas.drawLine(sx, 0f, sx, size.height, guidePaint) }
        guides.value.horizontalY.forEach { y -> val sy = vp.toScreenY(y, size.height, reference.heightPx.toFloat()); canvas.drawLine(0f, sy, size.width, sy, guidePaint) }
    }
    }
    if (boxes == null) Text("Scene geometry could not be resolved.", color = ArcstreamDesign.muted)
}
