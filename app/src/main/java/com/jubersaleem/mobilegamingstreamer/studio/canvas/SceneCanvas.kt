package com.jubersaleem.mobilegamingstreamer.studio.canvas

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneClockWidgets
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneEditorViewport
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLayer
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLoader
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.SceneLiveWidgets
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayLayerInput
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBoxes
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneSnapGuides
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransformResolve
import com.jubersaleem.mobilegamingstreamer.scene.SceneVideoProbe
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.WidgetMetricsBus
import com.jubersaleem.mobilegamingstreamer.scene.orientationMismatchHint
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
@Composable
fun ScenePreviewCanvas(
    scene: StreamScene,
    streamOrientation: String,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    selectedLayerId: String?,
    onSelectLayer: (String?) -> Unit
) {
    val p = LocalMgsPalette.current
    val localSession by com.jubersaleem.mobilegamingstreamer.scene.SceneDesignerSession.state.collectAsState()
    val localRenderedBitmap = localSession.frame?.takeIf {
        localSession.sceneId == scene.id && localSession.phase == "READY" &&
            ((it.height > it.width) == (scene.orientation == SceneDesignOrientation.PORTRAIT))
    }
    val captureFrame by com.jubersaleem.mobilegamingstreamer.scene.SceneCapturePreview.frames.collectAsState()
    val captureLifecycle = (LocalContext.current as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    DisposableEffect(captureLifecycle) {
        var subscribed = false
        fun syncSubscription() {
            val visible = captureLifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true
            if (visible && !subscribed) {
                com.jubersaleem.mobilegamingstreamer.scene.SceneCapturePreview.subscribe()
                subscribed = true
            } else if (!visible && subscribed) {
                com.jubersaleem.mobilegamingstreamer.scene.SceneCapturePreview.unsubscribe()
                subscribed = false
            }
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> syncSubscription() }
        captureLifecycle?.addObserver(observer)
        syncSubscription()
        onDispose {
            captureLifecycle?.removeObserver(observer)
            if (subscribed) com.jubersaleem.mobilegamingstreamer.scene.SceneCapturePreview.unsubscribe()
        }
    }
    var captureNow by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(captureFrame != null) {
        while (captureFrame != null) {
            captureNow = SystemClock.elapsedRealtime()
            delay(1_000L)
        }
    }
    val drawPaint = remember { Paint().apply { isAntiAlias = true } }
    val badgePaint = remember { Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER } }
    val previewContext = LocalContext.current
    val previewResolver = previewContext.contentResolver
    // R3: measuring moved to the shared helper (canvas, interim
    // inspector context, and home thumbnails measure identically).
    val measuredInputs = rememberMeasuredSceneInputs(scene)
    val refWidthPx = measuredInputs.refWidthPx
    val refHeightPx = measuredInputs.refHeightPx
    val textSize = measuredInputs.textSizePx
    val measured = measuredInputs.entries
    // H9 honest preview tick — recomposes each second only while a
    // dynamic layer is present. CLOCK shows real wall time; TIMER
    // counts from preview start as a live demo (labeled PREVIEW).
    val hasDynamicWidgets = remember(measured) {
        measured.any {
            it.first.kind == SceneLayerKind.CLOCK || it.first.kind == SceneLayerKind.TIMER ||
                it.first.kind == SceneLayerKind.VIEWERS || it.first.kind == SceneLayerKind.STATUS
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
    val viewportState = remember(scene.id, refWidthPx, refHeightPx) {
        mutableStateOf(SceneEditorViewport.default(refWidthPx, refHeightPx))
    }
    var viewport by viewportState
    // R5: snap session state — snapping defaults ON per session;
    // guides render only during a move drag (editor chrome only,
    // never persisted, encoded, or streamed).
    var snapOn by remember(scene.id) { mutableStateOf(true) }
    val guidesState = remember(scene.id) { mutableStateOf(SceneSnapGuides.EMPTY) }
    val guides by guidesState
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
                // K9: preview reads the same bus as the renderer (last-known
                // metrics; PREVIEW-labeled tick keeps it honest offline).
                SceneLayerKind.VIEWERS -> SceneLiveWidgets.renderViewers(WidgetMetricsBus.current)
                SceneLayerKind.STATUS -> SceneLiveWidgets.renderStatus(WidgetMetricsBus.current)
                else -> it.third
            }
        }
    }
    val kindById = remember(measured) { measured.associate { it.first.id to it.first.kind } }
    // K5: lock lives on the layer (editor-only, never in specs).
    val lockedById = remember(scene) { scene.layers.associate { it.id to it.locked } }
    val specById = remember(measured) { measured.associate { it.first.id to it.first } }
    // Content-only keys: dragging/rotating a layer must not re-decode media.
    // Decode on IO, never in composition on the main thread. produceState
    // cancellation prevents an obsolete request publishing into a newer scene.
    val mediaRequests = measured.filter {
        it.first.kind == SceneLayerKind.IMAGE || it.first.kind == SceneLayerKind.VIDEO
    }.map { Triple(it.first.id, it.first.kind, it.first.imageUri) }
    val imageById by androidx.compose.runtime.produceState<Map<String, androidx.compose.ui.graphics.ImageBitmap?>>(
        initialValue = emptyMap(), key1 = mediaRequests, key2 = previewResolver
    ) {
        value = emptyMap()
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            mediaRequests.associate { (id, kind, uri) ->
                id to if (uri == null) null
                else if (kind == SceneLayerKind.VIDEO) {
                    SceneVideoProbe.posterBitmap(previewContext, uri, 512)?.asImageBitmap()
                } else {
                    SceneImageLoader.loadThumbnailBitmap(previewResolver, uri, 512)?.asImageBitmap()
                }
            }
        }
    }
    // R4/K6: honest mismatch note only when the explicit stream
    // output differs from the scene canvas AND some layer has no
    // layout for the output side (those layers reuse the visible
    // placements — the pre-R4 behavior; AUTO follows the device and
    // fully-designed alternates need no warning). Copy + matrix are
    // pinned on the JVM via the pure helper.
    val mismatchHint = remember(scene.orientation, streamOrientation, scene.layers) {
        orientationMismatchHint(
            scene.orientation,
            streamOrientation,
            scene.layers.any { it.altPlacement == null }
        )
    }
    // Gesture loop reads (fresh via updated-state; the loop itself
    // keys on scene/selection/canvas dimensions, so animation ticks never break a
    // drag mid-stroke).
    val boxesForGestures = rememberUpdatedState(boxes)
    val layersForGestures = rememberUpdatedState(scene.layers)
    val snapOnForGestures = rememberUpdatedState(snapOn)
    val viewConfig = LocalViewConfiguration.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = (if (scene.orientation == SceneDesignOrientation.PORTRAIT) "9:16 PORTRAIT" else "16:9 LANDSCAPE") +
                " · DESIGN CANVAS · output: $streamOrientation",
            color = p.text, fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
        Text(text = if (localRenderedBitmap != null) "Rendered local scene · NOT broadcasting · edits update automatically" else captureFrame?.let {
            val age = ((captureNow - it.atMs).coerceAtLeast(0L) / 1000)
            if (age < 3) "Capture input · live low-rate preview · edits remain staged until Push Live"
            else "Last captured frame (${age}s) · static input or capture paused"
        } ?: "No capture frame · start local screen preview above to grant Android screen sharing.",
            color = p.muted, fontSize = 11.sp)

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
            ClayButton(
                label = "SNAP",
                onClick = { snapOn = !snapOn },
                style = if (snapOn) ClayButtonStyle.Filled else ClayButtonStyle.Raised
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
        val previewAspect = if (scene.orientation == SceneDesignOrientation.PORTRAIT) 9f / 16f else 16f / 9f
        val previewHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.60f)
            .coerceIn(200f, 600f)
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = (previewHeight * previewAspect).dp)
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
                    selectedId = selectedLayerId,
                    refWidthPx = refWidthPx,
                    refHeightPx = refHeightPx,
                    touchSlop = viewConfig.touchSlop,
                    snapEnabledState = snapOnForGestures,
                    guidesState = guidesState,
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
            } else if (boxes.none { it.enabled } && captureFrame == null && localRenderedBitmap == null) {
                Text(
                    text = if (boxes.isEmpty()) "Screen region reserved · no capture frame yet" else "Overlay layers hidden · no capture frame yet",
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
                    // Capture pixels and GL share the same placement resolver. Guides are editor-only.
                    localRenderedBitmap?.let { bitmap ->
                        drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null,
                            android.graphics.RectF(0f, 0f, size.width, size.height),
                            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    }
                    captureFrame?.takeIf { localRenderedBitmap == null }?.let { captured ->
                        val captureLayout = if (scene.screenLayout.isLegacy)
                            com.jubersaleem.mobilegamingstreamer.scene.SceneScreenLayout(
                                sizing = com.jubersaleem.mobilegamingstreamer.scene.SceneScreenSizing.FIT)
                            else scene.screenLayout
                        val placement = com.jubersaleem.mobilegamingstreamer.scene.SceneScreenLayoutResolver.resolve(
                            captureLayout, captured.sourceWidth, captured.sourceHeight, refWidthPx, refHeightPx)
                        placement?.let { plan ->
                            val crop = plan.window
                            val bitmap = captured.bitmap
                            val src = android.graphics.Rect(
                                (crop.left * bitmap.width).toInt(), (crop.top * bitmap.height).toInt(),
                                (crop.right * bitmap.width).toInt().coerceAtLeast(1),
                                (crop.bottom * bitmap.height).toInt().coerceAtLeast(1))
                            val d = plan.viewport
                            drawContext.canvas.nativeCanvas.drawBitmap(bitmap, src,
                                android.graphics.RectF(d.left * scale, d.top * baseY, d.right * scale, d.bottom * baseY),
                                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                        }
                    }
                    if (scene.orientation == SceneDesignOrientation.PORTRAIT) {
                        for (third in 1..2) drawLine(Color.White.copy(alpha = 0.32f),
                            androidx.compose.ui.geometry.Offset(0f, size.height * third / 3f),
                            androidx.compose.ui.geometry.Offset(size.width, size.height * third / 3f), 1f)
                    }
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
                        if (box.enabled && localRenderedBitmap == null) {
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
                        } else if (!box.enabled) {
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
                    // R5 snap guides (editor chrome — Canvas-local,
                    // drawn in the viewport transform like the boxes).
                    for (gx in guides.verticalX) {
                        drawLine(
                            color = p.accent,
                            start = androidx.compose.ui.geometry.Offset(gx * scale, 0f),
                            end = androidx.compose.ui.geometry.Offset(gx * scale, size.height),
                            strokeWidth = 2f
                        )
                    }
                    for (gy in guides.horizontalY) {
                        drawLine(
                            color = p.accent,
                            start = androidx.compose.ui.geometry.Offset(0f, gy * baseY),
                            end = androidx.compose.ui.geometry.Offset(size.width, gy * baseY),
                            strokeWidth = 2f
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
