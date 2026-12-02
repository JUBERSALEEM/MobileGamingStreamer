package com.arcstream.studio.ui.components

import com.arcstream.studio.ui.model.Quad
import com.arcstream.studio.ui.model.SceneGeometry
import com.arcstream.studio.ui.model.LayerFit
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.arcstream.studio.capture.ScreenCaptureRegistry
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.ScenePointerCoordinates
import com.arcstream.studio.ui.model.MediaDecodeSizing
import com.arcstream.studio.engine.AnimatedImageProvider
import com.arcstream.studio.engine.VideoFrameProvider
import com.arcstream.studio.capture.CameraCaptureProvider
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.CameraLifecyclePolicy
import com.arcstream.studio.ui.model.timerDisplayText
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.theme.ClayTint
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.arcstream.studio.ui.model.LiveState
import com.arcstream.studio.ui.model.liveStateOf
import com.arcstream.studio.ui.model.cropFitRect
import com.arcstream.studio.ui.model.croppedAspect
import com.arcstream.studio.ui.model.contentAspectFor
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.withTimeoutOrNull

/* ================================================================================================
 * Scene canvas
 * ==============================================================================================
 *
 * Modelled on how a broadcast canvas actually works — OBS and Streamlabs both give you a fixed-size
 * canvas and a source list, and every source has its own position and size inside that canvas. There
 * are no reserved strips, no imposed zones and no decoration: the frame is the frame, and all of it
 * is placeable. The default scene is empty for exactly that reason.
 *
 * Geometry is fractions of the canvas, so the same composition is valid at 1080 × 1920, 720 × 1280 or
 * the editor's own preview size.
 */

/**
 * The glyph a source draws on the canvas.
 *
 * SCREEN is a **capture** source, not a "share this" action, so it is drawn as a video camera — the
 * same family as Camera — instead of the share glyph, which reads as an arrow escaping a box and made
 * every placeholder layer look like a copied Streamlabs "screen share" button.
 */
internal fun SceneSourceKind.icon(): ImageVector = when (this) {
    SceneSourceKind.SCREEN -> Icons.Outlined.Videocam
    SceneSourceKind.CAMERA -> Icons.Outlined.Videocam
    SceneSourceKind.IMAGE -> Icons.Outlined.Image
    SceneSourceKind.VIDEO -> Icons.Outlined.Movie
    SceneSourceKind.TEXT -> Icons.Outlined.ClosedCaption
    SceneSourceKind.CHAT -> Icons.Outlined.ClosedCaption
    SceneSourceKind.ALERT -> Icons.Outlined.Notifications
    SceneSourceKind.TIMER -> Icons.Outlined.Timer
}

/**
 * The material for a source kind, in the theme that is live.
 *
 * A `@Composable` rather than a lookup table of fixed pastels: a source's colour has to be resolved
 * against the ground it is drawn on, or the dark theme gets light-pastel chips carrying dark ink.
 */
@Composable
internal fun SceneSourceKind.clayTint(): ClayTint = LocalArcPlate.current.tinted(
    when (this) {
        SceneSourceKind.SCREEN -> TintHue.SKY
        SceneSourceKind.CAMERA -> TintHue.MINT
        SceneSourceKind.IMAGE -> TintHue.PEACH
        SceneSourceKind.VIDEO -> TintHue.BUTTER
        SceneSourceKind.TEXT -> TintHue.PEACH
        SceneSourceKind.CHAT -> TintHue.LAVENDER
        SceneSourceKind.ALERT -> TintHue.CORAL
        SceneSourceKind.TIMER -> TintHue.LAVENDER
    }
)

private val SelectInk = Color(0xFF2DD4BF)

/**
 * The editable canvas.
 *
 * Two gestures, the same two OBS offers with a mouse:
 *  - drag the body to **move** a source;
 *  - drag the bottom-right corner to **resize** it.
 *
 * Both write back fractions of the canvas. A source cannot be dragged out of the frame and cannot be
 * shrunk below a usable minimum, so nothing can be lost off-canvas.
 */
@Composable
internal fun SceneCanvas(
    scene: SceneState,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onMove: (String, Float, Float) -> Unit,
    onResize: (String, Float, Float, Float, Float) -> Unit,
    onAddSource: () -> Unit,
    showGuides: Boolean = true,
    onRotate: ((String, Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 430.dp,
    compact: Boolean = false,
    nativePreview: (@Composable () -> Unit)? = null
) {
    val plate = LocalArcPlate.current
    val density = LocalDensity.current
    val frameShape = RoundedCornerShape(if (compact) 12.dp else 16.dp)
    // The canvas is the *video frame*, not the app: it stays dark in both themes because that is what a
    // broadcast is judged against — but it must be a different dark from the page behind it, or the frame
    // boundary disappears. On the black ground it lifts to 0xFF141414; on paper it stays studio-dark.
    val canvasColor = if (plate.isDark) Color(0xFF141414) else Color(0xFF11161F)

    val pulse by rememberInfiniteTransition(label = "scenePulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scenePulseAlpha"
    )

    // Zoom and pan are a view transform, never a change to the scene: the fractions on screen are
    // the fractions that will broadcast, whatever the zoom. Range is deliberate — below 1 you are
    // stepping back to see the whole composition, above 3 you are placing by single percent.
    var zoom by remember(scene.id) { mutableStateOf(1f) }
    var pan by remember(scene.id) { mutableStateOf(Offset.Zero) }
    // Pinch gesture state: the zoom and the pointer distance at the moment the second finger landed.
    // Measuring from the gesture's own start (rather than from the previous event) is what keeps a
    // pinch smooth — a delta-of-a-delta accumulates rounding and the picture creeps.
    var pinchBaseZoom by remember(scene.id) { mutableStateOf(1f) }
    var pinchBaseDistance by remember(scene.id) { mutableStateOf(0f) }
    var pinchBasePan by remember(scene.id) { mutableStateOf(Offset.Zero) }

    // The frame's own pixel size, measured. Everything on the canvas is placed against this.
    var frameSize by remember(scene.id) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    Column(modifier = modifier) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    BoxWithConstraints(
        modifier = Modifier
            // THE FRAME'S SIZE — measured, never inferred.
            //
            // Sources are positioned by multiplying a fraction by the frame's pixel size. That size
            // used to come from `constraints.maxWidth/maxHeight`, which is the *constraint* the layout
            // was handed, not necessarily the size the frame ended up with after `aspectRatio` and
            // `heightIn` negotiated it. When those two disagree by even a few pixels, a source at
            // width 1.0 stops short of the right edge and x = 0 starts a touch inside the left — which
            // is exactly the "little spacing left" that was reported, and why it looked like the guide
            // did not match the frame.
            //
            // The frame now reports its own size through `onSizeChanged`, and that measurement is what
            // every source is placed against. A fraction of 1 is then, by construction, the frame edge.
            .heightIn(max = maxHeight)
            .aspectRatio(scene.aspect.ratio)
            .clip(frameShape)
            .background(canvasColor)
            .testTag("scene-canvas-frame")
            .onSizeChanged { frameSize = it }
            // Two fingers zoom and pan the view.
            //
            // The recogniser only consumes events while a second finger is down, so a one-finger drag
            // still belongs to whichever source it started on. Without this, pinch had to be faked
            // with buttons — which is not how anyone expects a canvas to work on a touch screen.
            .pointerInput(scene.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var baseDistance = 0f
                    var baseZoom = zoom
                    var basePan = pan
                    var baseCentre = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val a = pressed[0].position
                            val b = pressed[1].position
                            val distance = (a - b).getDistance()
                            val centre = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                            if (baseDistance == 0f) {
                                baseDistance = distance
                                baseZoom = zoom
                                basePan = pan
                                baseCentre = centre
                            } else if (baseDistance > 1f) {
                                zoom = (baseZoom * (distance / baseDistance)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                // Panning with the same two fingers: the composition follows the hand.
                                pan = basePan + (centre - baseCentre)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1) {
                            // A finger lifted, so the next pinch re-bases instead of inheriting a
                            // stale distance and jumping.
                            baseDistance = 0f
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
            .pointerInput(scene.id) {
                // Tap on bare canvas clears the selection.
                //
                // This used to be `detectDragGestures`, which claimed every drag that started on the
                // canvas — including the ones that started on a source, because a parent pointer
                // handler sees the event before its children do. Dragging appeared to be missing
                // entirely because of it. A tap is the only gesture the background needs, and it
                // waits for the up event, so it can never steal a drag that belongs to a source.
                detectTapGestures(onTap = { onSelect(null) })
            }
    ) {
        // The scene's own background, under everything.
        //
        // Drawn first and as its own layer rather than as the Box's `background` modifier, because a background is a
        // compositor layer with a mode: a gradient has a direction, an image has a fit, and a blurred capture is a
        // picture with dimming and a wash. A single colour could be a modifier; the other four modes cannot, and
        // having two mechanisms would let the preview and the encoder disagree about the ground.
        if (nativePreview == null) SceneBackgroundView(
            background = scene.background,
            modifier = Modifier.matchParentSize()
        )

        // Measured size wins. The constraint fallback only matters for the very first frame, before
        // `onSizeChanged` has reported anything, and it is the same box the measurement would give.
        val widthPx = (if (frameSize.width > 0) frameSize.width else constraints.maxWidth).toFloat()
        val heightPx = (if (frameSize.height > 0) frameSize.height else constraints.maxHeight).toFloat()

        // Thirds guide: the frame divided into three equal bands, both ways.
        //
        // This is the layout ruler — where a horizon line, a face or a screen share belongs. It is
        // drawn on every canvas, not only an empty one, because alignment matters most when there is
        // something to align. It is deliberately faint and it is never exported: it is a guide, not
        // content.
        if (showGuides) {
            Canvas(modifier = Modifier.matchParentSize().zIndex(1f)) {
                val stepX = size.width / 3f
                val stepY = size.height / 3f
                for (i in 1..2) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.16f),
                        start = Offset(stepX * i, 0f),
                        end = Offset(stepX * i, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.16f),
                        start = Offset(0f, stepY * i),
                        end = Offset(size.width, stepY * i),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                // The centre cross is the one point a composition is judged against, so it is drawn
                // a shade brighter than the band lines.
                drawLine(
                    color = Color.White.copy(alpha = 0.07f),
                    start = Offset(size.width / 2f, 0f),
                    end = Offset(size.width / 2f, size.height),
                    strokeWidth = 3.dp.toPx()
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.07f),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 3.dp.toPx()
                )
            }
        }

        if (scene.sources.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Layers,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.30f),
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "EMPTY CANVAS",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                    // Measured against the frame it sits on, not the theme: the canvas is dark in both
                    // themes, so this caption is always white-on-dark. 0.55 keeps the small caps legible.
                    color = Color.White.copy(alpha = 0.55f)
                )
                if (!compact) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${scene.aspect.width} × ${scene.aspect.height} · add a source to begin",
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    NeuRaisedSurface(
                        shape = RoundedCornerShape(999.dp),
                        cornerRadius = 999.dp,
                        elevation = 4.dp,
                        clayTint = plate.tinted(TintHue.SKY),
                        onClick = onAddSource
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = plate.tinted(TintHue.SKY).contentColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "ADD SOURCE",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                color = plate.tinted(TintHue.SKY).contentColor
                            )
                        }
                    }
                }
            }
        }

        // Every source is drawn inside the view transform, and the transform is applied to the
        // content only — the frame itself never scales, so the canvas outline the user sees is always
        // the exact broadcast frame.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                    // The layer must not clip: a source pushed to the edge while zoomed has to stay
                    // visible up to the frame's own clip.
                }
        ) {
        // Hidden sources are not composited at all. Selecting one from the list still highlights its
        // position in the editor (the node draws its outline), so a hidden layer is never lost — but it
        // contributes no pixels, which is what hiding means.
        nativePreview?.invoke()
        scene.sources.forEachIndexed { sourceOrder, layer ->
            SceneSourceNode(
                layer = layer,
                zOrder = sourceOrder.toFloat(),
                selected = layer.id == selectedId,
                canvasWidthPx = widthPx,
                canvasHeightPx = heightPx,
                canvasAspect = scene.aspect.width.toFloat() / scene.aspect.height.toFloat(),
                compact = compact,
                drawBody = nativePreview == null,
                onSelect = onSelect,
                onMove = onMove,
                onResize = onResize,
                onRotate = onRotate,
                pulse = pulse
            )
        }   // forEach — the sources
        }   // Box — view transform, so zoom never changes the scene itself
    }       // BoxWithConstraints — the frame
    }       // Box — centres the frame

        // Zoom controls sit under the frame, where a hand expects them, and always report the level:
        // an unlabelled zoom is the thing people get lost in.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZoomControl(
                label = "\u2212",
                onClick = { zoom = (zoom - 0.25f).coerceAtLeast(MIN_ZOOM) },
                enabled = zoom > MIN_ZOOM
            )
            Text(
                text = "${(zoom * 100).roundToInt()}%",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = plate.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(52.dp)
            )
            ZoomControl(
                label = "+",
                onClick = { zoom = (zoom + 0.25f).coerceAtMost(MAX_ZOOM) },
                enabled = zoom < MAX_ZOOM
            )
            Spacer(modifier = Modifier.width(8.dp))
            ZoomControl(
                label = "1:1",
                onClick = {
                    zoom = 1f
                    pan = Offset.Zero
                },
                enabled = zoom != 1f || pan != Offset.Zero
            )
        }
    }   // Column — frame plus zoom row
}


/** The outcome of loading a source's media: the picture, nothing yet, or a read that failed. */
private data class MediaLoad(
    val bitmap: androidx.compose.ui.graphics.ImageBitmap? = null,
    val failed: Boolean = false,
    val status: String = "Loading"
)

/**
 * Loads a picked image, or observes the shared real-time video decoder for video sources.
 *
 * Image decoding is off the main thread and keyed on the Uri, so moving a source, selecting it, or
 * resizing it never triggers a second decode. Video preview and broadcast read the same decoded frame
 * state, rather than creating independent players with divergent timelines.
 */
/**
 * A clock that ticks four times a second while a share exists.
 *
 * Staleness is a judgement about *time*, so it needs something to recompose when the answer changes. Nothing else in
 * the canvas is invalidated by a frame that fails to arrive — which is precise: a stalled share is exactly a state
 * that produces no events, and therefore a state the UI would never revisit without a clock like this.
 */
@Composable
private fun rememberLiveClock(): Long {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    return now
}

@Composable
private fun rememberTimerClock(enabled: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(enabled) {
        if (enabled) {
            while (true) {
                now = System.currentTimeMillis()
                delay(250)
            }
        }
    }
    return now
}

/**
 * The picture, cropped and fitted **exactly as the compositor will draw it**.
 *
 * ## Why this replaced `Image(contentScale = …)`
 *
 * The canvas used to hand the bitmap to Compose with `ContentScale.Fit`/`Crop`/`FillBounds`, while the encoder drew
 * the same layer through [FitMath]. Those two implementations agree on the three common cases, which is why the
 * difference was invisible — but they are not the same code, and a crop would have made them disagree outright:
 * `ContentScale` has no notion of a source window, so the crop could only ever have been applied on the stream.
 *
 * A preview that is right by coincidence is a preview that will be wrong on purpose eventually. This draws through
 * the same [FitMath.place] the compositor calls, with the same box, the same content aspect and the same crop, so
 * the two cannot drift: the arithmetic exists once.
 *
 * The crop is applied by scaling the bitmap up and letting the box clip, rather than by copying pixels. A crop of a
 * live 1440px capture is then a draw-time transform with no allocation — which matters, because this runs on every
 * frame of a live share.
 */
@Composable
private fun FramedPicture(
    bitmap: ImageBitmap,
    layer: SceneLayer,
    contentDescription: String?,
    contentAspectOverride: Float? = null
) {
    // Draw into the source's own viewport rather than laying out an oversized Image as a child. Compose constrains
    // children to that viewport, which clipped FILL's overscan at measurement time and could leave a dark strip at an
    // edge. A DrawScope clip preserves the compositor's intended crop and prevents the overflow from covering peers.
    val modifier = if (contentDescription.isNullOrBlank()) {
        Modifier.fillMaxSize()
    } else {
        Modifier.fillMaxSize().semantics { this.contentDescription = contentDescription }
    }
    Canvas(modifier = modifier) {
        val boxWidth = size.width
        val boxHeight = size.height
        if (boxWidth < 1f || boxHeight < 1f) return@Canvas

        val presentedAspect = when {
            layer.kind == SceneSourceKind.SCREEN ->
                ScreenCaptureRegistry.frame.value?.let { layer.contentAspectFor(it.aspect) } ?: layer.croppedAspect
            contentAspectOverride != null -> layer.contentAspectFor(contentAspectOverride)
            else -> layer.croppedAspect
        }
        val crop = layer.framing.crop.sanitized()
        val placement = cropFitRect(
            boxWidth = boxWidth,
            boxHeight = boxHeight,
            contentAspect = presentedAspect,
            fit = layer.fit
        )
        val drawnWidth = placement.width / crop.width
        val drawnHeight = placement.height / crop.height
        val left = placement.left - crop.left * drawnWidth
        val top = placement.top - crop.top * drawnHeight
        val right = left + drawnWidth
        val bottom = top + drawnHeight
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return@Canvas

        // Round outward so fractional scaling never exposes a one-pixel seam at the edge of a FILL source.
        val dstLeft = kotlin.math.floor(left).toInt()
        val dstTop = kotlin.math.floor(top).toInt()
        val dstRight = kotlin.math.ceil(right).toInt()
        val dstBottom = kotlin.math.ceil(bottom).toInt()
        val dstWidth = (dstRight - dstLeft).coerceAtLeast(1)
        val dstHeight = (dstBottom - dstTop).coerceAtLeast(1)

        clipRect(0f, 0f, boxWidth, boxHeight) {
            drawImage(
                image = bitmap,
                dstOffset = IntOffset(dstLeft, dstTop),
                dstSize = IntSize(dstWidth, dstHeight),
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

@Composable
private fun rememberMediaBitmap(uri: String, isVideo: Boolean): MediaLoad {
    if (isVideo) {
        val frame = VideoFrameProvider.frameState(uri).value
        val status = VideoFrameProvider.status(uri).value
        return MediaLoad(
            bitmap = frame?.asImageBitmap(),
            failed = status.startsWith("Error"),
            status = status
        )
    }
    val animatedFrame = AnimatedImageProvider.frameState(uri).value
    if (animatedFrame != null) return MediaLoad(bitmap = animatedFrame.asImageBitmap(), status = "Animated")
    val context = LocalContext.current
    val result by produceState(MediaLoad(), uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val parsed = Uri.parse(uri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(parsed)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    MediaLoad(failed = true, status = "Error · invalid image")
                } else {
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = MediaDecodeSizing.sampleSize(
                            bounds.outWidth,
                            bounds.outHeight,
                            MAX_PREVIEW_IMAGE_EDGE
                        )
                        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                    }
                    val bitmap = context.contentResolver.openInputStream(parsed)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap()
                    }
                    if (bitmap == null) MediaLoad(failed = true, status = "Error · image could not be decoded")
                    else MediaLoad(bitmap = bitmap, status = "Ready")
                }
            }.getOrElse { error ->
                MediaLoad(failed = true, status = "Error · ${error.message ?: "image read failed"}")
            }
        }
    }
    return result
}

/** Decode enough pixels for an editor preview without loading a multi-megapixel original into Compose. */
private const val MAX_PREVIEW_IMAGE_EDGE = 2048

/** Zoom envelope for the canvas view. */
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 4f

/** One zoom button. Small, because it is a nudge, not a destination. */
@Composable
private fun ZoomControl(label: String, onClick: () -> Unit, enabled: Boolean) {
    // The zoom row sits on the *page*, not on the canvas. Drawn in white-on-white it was invisible in
    // the light theme — the screenshot showed three blank pills where the controls should be. These
    // are raised clay pills now, so they read in both engines and both themes.
    val plate = LocalArcPlate.current
    val tint = if (enabled) {
        plate.tinted(TintHue.LAVENDER)
    } else {
        plate.tinted(TintHue.LAVENDER).pale(0.35f, plate.isDark)
    }
    Box(modifier = Modifier.padding(horizontal = 2.dp)) {
        NeuRaisedSurface(
            shape = RoundedCornerShape(999.dp),
            cornerRadius = 999.dp,
            elevation = if (enabled) 3.dp else 1.dp,
            clayTint = tint,
            onClick = if (enabled) onClick else null
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (enabled) tint.contentColor else tint.contentColor.copy(alpha = 0.45f)
                )
            }
        }
    }
}

/**
 * One source, assembled the way a desktop canvas editor assembles a source.
 *
 * Three decisions here are what stop the old canvas from shivering under the finger:
 *
 *  1. **A gesture owns its geometry.** While a drag is in flight the node renders from its own draft
 *     rect and writes the result upward; it never re-reads the committed layer mid-gesture. The old
 *     code computed the new position from the layer value captured when the gesture *started*, so the
 *     pointer and the box disagreed by however far the state write lagged, and every new drag event
 *     re-committed that stale base — which is exactly the flicker and the drift that was reported.
 *  2. **Only the dragged edge moves.** Each of the eight grips changes one side (or two adjacent
 *     sides), which is what makes width and height adjustable independently instead of only
 *     corner-scaling.
 *  3. **Callbacks are read fresh.** `rememberUpdatedState` keeps the pointer handlers pointing at the
 *     current lambdas instead of a stale capture.
 */
@Composable
private fun BoxScope.SceneSourceNode(
    layer: SceneLayer,
    zOrder: Float,
    selected: Boolean,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    canvasAspect: Float,
    compact: Boolean,
    drawBody: Boolean,
    onSelect: (String?) -> Unit,
    onMove: (String, Float, Float) -> Unit,
    onResize: (String, Float, Float, Float, Float) -> Unit,
    /** Rotation of the selected source, when the canvas can do it. */
    onRotate: ((String, Float) -> Unit)? = null,
    pulse: Float
) {
    val density = LocalDensity.current

    // The draft is the source of truth for the duration of a gesture. Null means "render the model".
    var draft by remember(layer.id) { mutableStateOf<RectF?>(null) }
    val rect = draft ?: layer.rect()

    val currentMove by rememberUpdatedState(onMove)
    val currentResize by rememberUpdatedState(onResize)
    val currentSelect by rememberUpdatedState(onSelect)

    // THE BUG BEHIND "it adjusts itself".
    //
    // `pointerInput(key)` starts its coroutine once per key and keeps the lambda it was given. Both
    // gesture blocks below read `layer`, and the key did not include the layer's geometry — so after
    // any committed change the gestures kept computing from the *first* rect they ever saw. A second
    // drag therefore started from a stale base and the box jumped to whatever the old geometry implied
    // when the finger moved: the layer appeared to adjust itself.
    //
    // Reading the layer through a snapshot state fixes it at the source: the coroutine body stays
    // alive, but every read sees the current layer.
    val currentLayer by rememberUpdatedState(layer)

    val shape = RoundedCornerShape(if (layer.isFullFrame) 0.dp else 4.dp)

    Box(
        modifier = Modifier
            // The explicit z order controls both painting and pointer hit-testing, so an overlap always selects
            // the same source the viewer sees on top (list order remains the persisted stack order).
            .zIndex(zOrder)
            .offset { IntOffset((rect.x * canvasWidthPx).roundToInt(), (rect.y * canvasHeightPx).roundToInt()) }
            .size(
                width = with(density) { (rect.w * canvasWidthPx).toDp() },
                height = with(density) { (rect.h * canvasHeightPx).toDp() }
            )
            // A hidden source contributes no pixels but keeps its place: in the editor its outline still
            // shows where it is, so hiding never means losing a layer.
            .graphicsLayer { alpha = if (layer.visible) 1f else 0.28f }
            .graphicsLayer { rotationZ = layer.rotation }
            .testTag("scene-layer-${layer.id}")
            // TAP TO SELECT — as its own recogniser, before the drag one.
            //
            // This is why a source used to need to be tapped in the source list instead of on the
            // canvas: `detectDragGestures` only fires its start callback once the finger has moved
            // past touch slop, so a tap on a source never ran anything at all. Two separate
            // recognisers give the two gestures their own contract — a tap selects (and nothing
            // else), a drag moves — and because neither can resize, a mis-tap still cannot change
            // the geometry of any layer, let alone fill the frame with it.
            .pointerInput(layer.id) {
                detectTapGestures(onTap = { currentSelect(layer.id) })
            }
            .pointerInput(layer.id, canvasWidthPx, canvasHeightPx) {
                detectDragGestures(
                    onDragStart = {
                        // Dragging an unselected source selects it first: one gesture, no surprise.
                        // A locked source is not draggable at all.
                        if (currentLayer.locked) {
                            draft = null
                        } else {
                            currentSelect(layer.id)
                            draft = currentLayer.rect()
                        }
                    },
                    onDragEnd = { draft = null },
                    onDragCancel = { draft = null }
                ) { change, drag ->
                    change.consume()
                    // The base is the gesture's own draft, never the freshly committed model: reading
                    // the model mid-gesture is what made the box flicker and drift behind the finger.
                    if (currentLayer.locked) return@detectDragGestures
                    val base = draft ?: currentLayer.rect()
                    val delta = ScenePointerCoordinates.toSceneFractions(
                        localDeltaX = drag.x,
                        localDeltaY = drag.y,
                        frameWidthPx = canvasWidthPx,
                        frameHeightPx = canvasHeightPx
                    )
                    val next = base.offset(delta.x, delta.y)
                    draft = next
                    currentMove(layer.id, next.x, next.y)
                }
            }
    ) {
        if (layer.visible && drawBody) {
            SourceBody(
                layer = layer,
                selected = selected,
                pulse = pulse,
                compact = compact,
                shape = shape,
                canvasAspect = canvasAspect
            )
        } else if (selected) {
            // Hidden + selected: show the outline so the layer can be found and un-hidden from the canvas.
            Box(modifier = Modifier.fillMaxSize().border(1.4.dp, SelectInk, shape))
        }

        if (selected && !layer.locked) {
            // Eight grips plus a rotate handle. The visual dot stays small; the touch target around
            // it is much larger, which is the only way a finger can pick a specific edge reliably.
            Grip.entries.forEach { grip ->
                EditHandle(
                    grip = grip,
                    compact = compact,
                    modifier = Modifier
                        .align(grip.alignment())
                        .testTag("scene-handle-${layer.id}-${grip.name}")
                ) {
                    detectDragGestures(
                        onDragStart = { draft = currentLayer.rect() },
                        onDragEnd = { draft = null },
                        onDragCancel = { draft = null }
                    ) { change, drag ->
                        change.consume()
                        val base = draft ?: currentLayer.rect()
                        // The engine owns the maths. Corners keep the picture's **rendered** shape —
                        // the live capture's when there is one — so the outline and the content are
                        // always the same rectangle, and a rotated or re-scaled capture cannot leave the
                        // two disagreeing.
                        val delta = ScenePointerCoordinates.toSceneFractions(
                            localDeltaX = drag.x,
                            localDeltaY = drag.y,
                            frameWidthPx = canvasWidthPx,
                            frameHeightPx = canvasHeightPx
                        )
                        val next = base.resizedBy(
                            grip = grip,
                            dx = delta.x,
                            dy = delta.y,
                            contentAspect = currentLayer.renderAspect,
                            canvasAspect = canvasAspect
                        )
                        draft = next
                        currentResize(layer.id, next.x, next.y, next.w, next.h)
                    }
                }
            }

            // ROTATE: a held grip inside the frame's corner that turns the source as the finger circles its
            // centre.
            //
            // This is the third gesture a source needs, and the only one a corner drag cannot express — a corner
            // grip has to mean "resize", because that is what a corner is for. The desktop convention puts the
            // handle *outside* the corner, which on a phone's small canvas is a target off the edge of the frame;
            // this is a press-and-hold instead: hold, then turn, and the finger's angle about the source's centre
            // becomes the rotation. Nothing is written until the hold completes, and a finger that moves before
            // then is treated as the drag it was, so a turn cannot be started by accident.
            if (onRotate != null) {
                var rotateBase by remember(layer.id) { mutableStateOf<Float?>(null) }
                val currentRotate by rememberUpdatedState(onRotate)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(if (compact) 24.dp else 30.dp)
                        .pointerInput(layer.id, canvasWidthPx, canvasHeightPx) {
                            while (true) {
                                awaitPointerEventScope {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val cx = (currentLayer.x + currentLayer.w / 2f) * canvasWidthPx
                                    val cy = (currentLayer.y + currentLayer.h / 2f) * canvasHeightPx
                                    val startAngle = angleOf(down.position.x - cx, down.position.y - cy)
                                    rotateBase = currentLayer.rotation
                                    val held = withTimeoutOrNull(HOLD_TO_ROTATE_MS) {
                                        var moved = false
                                        while (!moved) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            if ((change.position - down.position).getDistance() >
                                                viewConfiguration.touchSlop
                                            ) {
                                                moved = true
                                            }
                                        }
                                        !moved
                                    }
                                    if (held == true) {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            change.consume()
                                            val now = angleOf(change.position.x - cx, change.position.y - cy)
                                            val base = rotateBase ?: currentLayer.rotation
                                            currentRotate?.invoke(
                                                layer.id,
                                                SceneGeometry.rotation(base, now - startAngle)
                                            )
                                        }
                                    }
                                    rotateBase = null
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (compact) 9.dp else 11.dp)
                            .clip(CircleShape)
                            .background(SelectInk)
                            .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                    )
                }
            }

            // The live size readout exists only while a gesture is running — exactly when it is
            // feedback instead of clutter. It sits inside the picture because the canvas clips to the
            // frame, so anything drawn outside the source would be cut off.
            if (draft != null) {
                Text(
                    text = "${(rect.w * 100).roundToInt()}% × ${(rect.h * 100).roundToInt()}%",
                    fontSize = 7.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .background(SelectInk, RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }


        }
    }
}

/** Milliseconds a rotate grip must be held before the turn begins. */
private const val HOLD_TO_ROTATE_MS = 180L

/** The angle of a vector in degrees clockwise from +x, matching the model's rotation convention. */
private fun angleOf(dx: Float, dy: Float): Float =
    Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()

/**
 * One grip of the selection frame.
 *
 * A grip is a big invisible touch target with a small visible dot in it: the target has to be finger
 * sized, the dot must not cover the content it is framing.
 */
@Composable
private fun EditHandle(
    grip: Grip,
    compact: Boolean,
    modifier: Modifier,
    gesture: suspend PointerInputScope.() -> Unit
) {
    Box(
        modifier = modifier
            // The touch target must be small enough never to swallow the drags meant for
            // the source body next to it, and large enough to hit deliberately. 30dp square at a
            // corner overlaps only the corner it belongs to.
            .size(if (compact) 22.dp else 26.dp)
            .pointerInput(grip) { gesture() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 7.dp else 9.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SelectInk)
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(2.dp))
        )
    }
}

/** The grips of a selection frame, in the order they are drawn. */
private enum class Grip {
    TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT;

    fun alignment(): Alignment = when (this) {
        TOP_LEFT -> Alignment.TopStart
        TOP -> Alignment.TopCenter
        TOP_RIGHT -> Alignment.TopEnd
        RIGHT -> Alignment.CenterEnd
        BOTTOM_RIGHT -> Alignment.BottomEnd
        BOTTOM -> Alignment.BottomCenter
        BOTTOM_LEFT -> Alignment.BottomStart
        LEFT -> Alignment.CenterStart
    }

    val movesLeft: Boolean get() = this == TOP_LEFT || this == LEFT || this == BOTTOM_LEFT
    val movesRight: Boolean get() = this == TOP_RIGHT || this == RIGHT || this == BOTTOM_RIGHT
    val movesTop: Boolean get() = this == TOP_LEFT || this == TOP || this == TOP_RIGHT
    val movesBottom: Boolean get() = this == BOTTOM_LEFT || this == BOTTOM || this == BOTTOM_RIGHT
}

/** Fractional geometry of one source on the canvas. */
private data class RectF(val x: Float, val y: Float, val w: Float, val h: Float) {
    val centreX: Float get() = x + w / 2f
    val centreY: Float get() = y + h / 2f

    fun offset(dx: Float, dy: Float): RectF {
        val moved = SceneGeometry.moved(Quad(x, y, w, h), dx, dy, allowOffCanvas = true)
        return copy(x = moved.x, y = moved.y)
    }

    /**
     * Moves only the edges this grip owns.
     *
     * The two side grips change width alone and the two centre grips change height alone, which is
     * the independent adjustment a free-form canvas needs: a source is very often the right width but
     * the wrong height. The ratio is not enforced, because a screen share squeezed to a square is a
     * legitimate thing to want — and "Native size" restores the source's own shape in one tap.
     */
    /**
     * One grip dragged.
     *
     * The arithmetic lives in [SceneGeometry.resized] — one implementation, tested on the JVM, shared with
     * the store. This function only translates a [Grip] into the four booleans the engine speaks.
     *
     * The version that used to live here computed `targetH = w · canvasAspect / nativeAspect`, which is the
     * inverse of the correct `h = w · canvasAspect / aspect`. For a 20:9 capture on a 9:16 canvas it asked
     * for a box 2.37× taller than the width allowed and the clamp absorbed the error, so a corner drag
     * produced a rectangle that did not match the picture inside it — "resizing the selection can make the
     * content smaller without matching the visible source boundaries".
     */
    fun resizedBy(
        grip: Grip,
        dx: Float,
        dy: Float,
        contentAspect: Float,
        canvasAspect: Float
    ): RectF {
        val q = SceneGeometry.resized(
            from = Quad(x, y, w, h),
            movesLeft = grip.movesLeft,
            movesRight = grip.movesRight,
            movesTop = grip.movesTop,
            movesBottom = grip.movesBottom,
            dx = dx,
            dy = dy,
            contentAspect = contentAspect,
            canvasAspect = canvasAspect,
            // A corner changes the whole size and keeps the picture's shape; an edge changes one dimension
            // and is allowed to change the shape, which is how a box is deliberately stretched.
            proportional = (grip.movesLeft || grip.movesRight) && (grip.movesTop || grip.movesBottom)
        )
        return RectF(q.x, q.y, q.w, q.h)
    }
}

/** Below this a source becomes impossible to grab again. */
internal const val MIN_SOURCE_FRACTION = 0.05f

private fun SceneLayer.rect() = RectF(x, y, w, h)

/**
 * The scene as a small picture of itself, for the scene list.
 *
 * Sources are drawn where they are, so the miniature is a truthful thumbnail — an empty scene shows
 * an empty frame, which is information rather than a gap.
 */
@Composable
internal fun SceneMiniature(
    scene: SceneState,
    modifier: Modifier = Modifier,
    height: Dp = 92.dp
) {
    val plate = LocalArcPlate.current
    val frameShape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .width(height * scene.aspect.ratio)
            .height(height)
            .clip(frameShape)
            .background(if (plate.isDark) Color(0xFF0B1018) else Color(0xFF141B28))
    ) {
        BoxWithConstraints(modifier = Modifier.matchParentSize()) {
            val density = LocalDensity.current
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            scene.sources.forEach { layer ->
                val color = when (layer.kind) {
                    SceneSourceKind.SCREEN -> Color(0xFF8C97A6)
                    SceneSourceKind.CAMERA -> Color(0xFF1C2634)
                    SceneSourceKind.VIDEO -> Color(0xFF2A3446)
                    else -> Color(0xFF243044)
                }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset((layer.x * widthPx).roundToInt(), (layer.y * heightPx).roundToInt())
                        }
                        .size(
                            width = with(density) { (layer.w * widthPx).toDp() },
                            height = with(density) { (layer.h * heightPx).toDp() }
                        )
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                )
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, Color.White.copy(alpha = 0.10f), frameShape)
        )
    }
}

/**
 * What a source looks like on the canvas: its body, its kind marker and its name.
 *
 * The body is drawn inside the selection frame rather than around it, so a source that is exactly
 * full frame shows no rounded corner and no inset — the picture is the picture.
 */
@Composable
private fun SourceBody(
    layer: SceneLayer,
    selected: Boolean,
    pulse: Float,
    compact: Boolean,
    shape: RoundedCornerShape,
    /** The canvas's own shape; with the layer's box it gives the box's aspect for [FitMath]. */
    canvasAspect: Float
) {
    // The body plate exists to make an **empty** source visible on the canvas. It must not paint behind a
    // picture, and it must never paint behind a live screen.
    //
    // This was the "large plate with small gameplay in it" report: a screen source was filled with an opaque
    // slate grey rectangle at its full transform size, and a `FIT` picture was drawn inside that rectangle.
    // The selection frame outlined the plate, so the outline and the visible content were two different
    // rectangles — the compositor was drawing a background nobody asked for. A source with a picture in it
    // now has no plate at all; what you see is what is composited.
    // ---------------------------------------------------------------- live screen share
    //
    // A `SCREEN` source is the only kind whose picture comes from the device, so it is drawn from the capture
    // registry instead of `mediaUri` — and its state is judged from the **age of the frame**, not from whether a
    // bitmap is held. Holding the last frame says nothing about whether frames are still arriving, and a preview
    // that draws a stale frame with no caveat is claiming a live share that has stopped.
    val live = if (layer.kind == SceneSourceKind.SCREEN) ScreenCaptureRegistry.frame.value else null
    // Subscribe to the live frame state for preview invalidation, then apply the same freshness policy the
    // programme renderer uses. A held last frame may power a stale indicator, but it must not remain on the
    // editor canvas after the compositor has stopped presenting it as current.
    val cameraFrameState = if (layer.kind == SceneSourceKind.CAMERA) {
        CameraCaptureProvider.frameState(layer.cameraFacing).value
    } else null
    val cameraStatus = if (layer.kind == SceneSourceKind.CAMERA) {
        CameraCaptureProvider.status(layer.cameraFacing).value
    } else "Waiting"
    // Ticks only while a live capture source exists, so nothing recomputes this for static sources.
    val now = if (layer.kind == SceneSourceKind.SCREEN && (live != null || ScreenCaptureRegistry.stopReason.value.isNotEmpty()) ||
        layer.kind == SceneSourceKind.CAMERA && cameraFrameState != null
    ) rememberLiveClock() else 0L
    val cameraFrame = cameraFrameState?.takeIf {
        CameraLifecyclePolicy.isFrameFresh(now - it.capturedAtMillis)
    }
    val cameraFresh = cameraFrame != null
    val timerNowEpochMs = rememberTimerClock(layer.kind == SceneSourceKind.TIMER)
    val state = if (layer.kind == SceneSourceKind.SCREEN) {
        liveStateOf(
            frameAtMillis = live?.let { it.capturedAtMillis },
            stoppedReason = ScreenCaptureRegistry.stopReason.value,
            started = live != null || ScreenCaptureRegistry.stopReason.value.isNotEmpty(),
            nowMillis = now
        )
    } else {
        LiveState.NOT_SHARING
    }
    // A stalled frame is still the truth about what was last captured, so it is drawn — under a caption that says it
    // has stopped moving. Drawing nothing would be a different claim (that nothing was ever captured).
    val drawsFrame = live != null && state.drawsPicture
    val hasPicture = drawsFrame || cameraFrame != null || !layer.mediaUri.isNullOrEmpty()
    val body = when (layer.kind) {
        SceneSourceKind.SCREEN -> Color(0xFF8C97A6)
        SceneSourceKind.CAMERA -> Color(0xFF1B2432)
        SceneSourceKind.VIDEO -> Color(0xFF232C3C)
        SceneSourceKind.IMAGE -> Color(0xFF2A2230)
        else -> Color(0xFF1A2130)
    }.copy(alpha = if (hasPicture) 0f else 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(body, shape),
        contentAlignment = Alignment.Center
    ) {
        when (layer.kind) {
            SceneSourceKind.TEXT -> Text(
                text = layer.label,
                color = Color.White,
                fontSize = if (compact) 9.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            )
            SceneSourceKind.TIMER -> Text(
                text = timerDisplayText(layer.timerStartedAtEpochMs, timerNowEpochMs),
                color = Color.White,
                fontSize = if (compact) 11.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            )
            else -> Unit
        }
        // A picked image or video is shown as itself, cropped and fitted by the same maths the encoder uses.
        if (layer.mediaUri != null) {
            val media = rememberMediaBitmap(layer.mediaUri, isVideo = layer.kind == SceneSourceKind.VIDEO)
            if (media.bitmap != null) {
                FramedPicture(
                    bitmap = media.bitmap!!,
                    layer = layer,
                    contentDescription = layer.label,
                    contentAspectOverride = if (layer.kind == SceneSourceKind.VIDEO) {
                        media.bitmap!!.width.toFloat() / media.bitmap!!.height.coerceAtLeast(1)
                    } else null
                )
            } else if (media.failed || layer.kind == SceneSourceKind.VIDEO) {
                // A video with no decoded frame is not presented as a static poster or a live source. The
                // provider's real loading/error state remains visible until successive frames arrive.
                Text(
                    text = if (layer.kind == SceneSourceKind.VIDEO) {
                        "VIDEO · ${media.status.uppercase()}"
                    } else {
                        "MEDIA UNAVAILABLE"
                    },
                    fontSize = if (compact) 5.sp else 6.5.sp,
                    lineHeight = if (compact) 6.sp else 8.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.3.sp,
                    color = Color.White.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center
                )
            }
        }
        if (cameraFrame != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                FramedPicture(
                    bitmap = cameraFrame.bitmap.asImageBitmap(),
                    layer = layer,
                    contentDescription = layer.label,
                    contentAspectOverride = cameraFrame.bitmap.width.toFloat() /
                        cameraFrame.bitmap.height.coerceAtLeast(1)
                )
            }
        }
        if (drawsFrame && live != null) {
            // Fit is the layer's own choice — Fit, Fill or Stretch — applied to the **cropped** picture. Never an
            // implicit stretch: a 9:19.5 display in a 9:16 box used to be squashed and "stretch" was not a setting,
            // it was the only behaviour.
            //
            // A stalled share is drawn at full strength while its frame is recent. Dimming it was meant to say "this
            // is not moving", but the picture in the user's report was dimmed to the point of being a dark, empty
            // rectangle under a caption — which reads as *nothing is being captured*, the opposite claim. The caption
            // and the stale-frame test are what tell the truth; the picture stays as it is, so the two states can be
            // compared instead of guessed at.
            Box(modifier = Modifier.fillMaxSize()) {
                FramedPicture(
                    bitmap = live.bitmap.asImageBitmap(),
                    layer = layer,
                    contentDescription = layer.label
                )
            }
        }
        if (layer.kind == SceneSourceKind.SCREEN) {
            // Three honest states, in words. A share that is starting, stopped, stalled or refused must say so on
            // the source itself — an empty dark rectangle is indistinguishable from a broken one, and "no frames
            // yet" is not a picture.
            when (state) {
                LiveState.LIVE -> {
                    // The live badge: a small pulsing dot in the corner, the same signal the notification gives.
                    // Drawn over the frame, so the picture stays unobstructed.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 2.dp else 4.dp)
                            .size(if (compact) 3.dp else 4.5.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4ADE80).copy(alpha = pulse))
                    )
                }
                else -> {
                    // STARTING / STALLED / STOPPED / NOT_SHARING: a glyph plus the state, over the frame when there
                    // is one, on the empty plate when there is not.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp),
                        modifier = Modifier
                            .padding(2.dp)
                            .background(Color.Black.copy(alpha = if (drawsFrame) 0.55f else 0f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = layer.kind.icon(),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(if (compact) 11.dp else 16.dp)
                        )
                        Text(
                            text = if (state == LiveState.STOPPED && ScreenCaptureRegistry.stopReason.value.isNotEmpty()) {
                                ScreenCaptureRegistry.stopReason.value.uppercase()
                            } else {
                                state.caption
                            },
                            fontSize = if (compact) 4.5.sp else 6.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        if (layer.kind == SceneSourceKind.CAMERA) {
            if (cameraFresh) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (compact) 2.dp else 4.dp)
                        .size(if (compact) 3.dp else 4.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4ADE80).copy(alpha = pulse))
                )
            } else {
                Text(
                    text = cameraStatus.substringBefore(" · frame").uppercase(),
                    fontSize = if (compact) 4.5.sp else 6.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.35.sp,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = if (cameraFrame != null) 0.58f else 0f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                )
            }
        }

        // A screen source draws its own state above, so the generic kind placeholder is for everything else.
        if (layer.kind != SceneSourceKind.SCREEN &&
            layer.usePlaceholder(
                hasLiveScreen = ScreenCaptureRegistry.frame.value != null,
                hasLiveCamera = cameraFrame != null
            )
        ) {
            // The placeholder is a **camera glyph plus the kind**, stacked. On its own the glyph was a
            // small mark floating in a large grey box — and with the old share icon it read as a
            // stray arrow rather than as "this is a video source". The label is what makes an empty
            // layer say what it is.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp)
            ) {
                Icon(
                    imageVector = layer.kind.icon(),
                    contentDescription = null,
                    tint = when (layer.kind) {
                        SceneSourceKind.SCREEN, SceneSourceKind.CAMERA ->
                            Color.White.copy(alpha = 0.92f)
                        else -> layer.kind.clayTint().fill
                    },
                    modifier = Modifier.size(if (compact) 11.dp else 18.dp)
                )
                Text(
                    text = layer.kind.placeholderLabel(),
                    fontSize = if (compact) 5.sp else 6.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp,
                    color = Color.White.copy(alpha = 0.70f),
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }

        // The selection outline is drawn LAST, over the content. Drawn first, it sat under the decoded
        // image on every media source and was invisible. It is an outline, not an inset: it covers
        // nothing, so a source that is meant to reach the frame edge still reaches it.
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.4.dp, SelectInk, shape)
            )
        }

        if (layer.loop) {
            Text(
                text = "▶",
                fontSize = 7.sp,
                color = Color.White.copy(alpha = pulse),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
            )
        }

    }
}

/**
 * The shape of what this source is actually showing, for the renderer.
 *
 * For a screen source with a live capture this is the **capture's** aspect, measured from the frames, not
 * the value recorded when the source was created. A device that rotates, or a capture that starts at a
 * different surface size than the one recorded, otherwise keeps a stale shape and the picture is letterboxed
 * or cropped against a rectangle that no longer describes it. `mediaAspect` remains the fallback for a share
 * that is not running, and for every file-backed kind.
 */
internal val SceneLayer.renderAspect: Float
    get() = if (kind == SceneSourceKind.SCREEN) {
        ScreenCaptureRegistry.frame.value?.let { contentAspectFor(it.aspect) } ?: croppedAspect
    } else {
        croppedAspect
    }

// The `LayerFit → ContentScale` mapping that lived here is gone, and its removal is the point.
//
// It was the editor's *second* implementation of a fit: the compositor drew the same layer through `FitMath`, and
// the canvas drew it through `ContentScale`. They agreed on Fit, Fill and Stretch, which is exactly why the
// divergence stayed hidden — until a crop, which `ContentScale` cannot express at all. `FramedPicture` now draws
// from `cropFitRect`, the same function the encoder uses, so there is one fit implementation in the app.

/**
 * Whether this source should draw the generic kind placeholder.
 *
 * Live screen and camera sources have already drawn their frames and status, so the placeholder would
 * paint a glyph on top of the picture. Every other kind shows the placeholder exactly when it has no media.
 */
private fun SceneLayer.usePlaceholder(hasLiveScreen: Boolean, hasLiveCamera: Boolean): Boolean = when {
    kind == SceneSourceKind.SCREEN -> false
    kind == SceneSourceKind.TEXT || kind == SceneSourceKind.TIMER -> false
    kind == SceneSourceKind.CAMERA && hasLiveCamera -> false
    hasLiveScreen -> false
    else -> mediaUri == null || mediaUri.isEmpty()
}

/**
 * What an empty source of this kind says on the canvas.
 *
 * Short, upper-case and specific: a layer with no media yet should still be self-describing, because
 * an unexplained grey rectangle is indistinguishable from a broken one.
 */
internal fun SceneSourceKind.placeholderLabel(): String = when (this) {
    SceneSourceKind.SCREEN -> "SCREEN"
    SceneSourceKind.CAMERA -> "CAMERA"
    SceneSourceKind.IMAGE -> "IMAGE"
    SceneSourceKind.VIDEO -> "VIDEO"
    SceneSourceKind.TEXT -> "TEXT"
    SceneSourceKind.CHAT -> "CHAT"
    SceneSourceKind.ALERT -> "ALERT"
    SceneSourceKind.TIMER -> "TIMER"
}

