package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.capture.CameraCaptureProvider
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SourceCrop
import com.arcstream.studio.ui.model.SourceFraming
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.TintHue
import kotlin.math.roundToInt
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted

/**
 * Framing a source: the focused interaction the crop needs.
 *
 * ## Why this is a whole screen and not a control in the inspector
 *
 * Framing is a different task from composing. In the composer the user is deciding *where a thing goes*; here they
 * are deciding *what the thing is*, looking at their own picture at the largest size the phone can give it, with
 * their thumb over the part they are choosing. Mixing that into the inspector would make both worse: the canvas
 * would have to shrink to make room for a crop window, and the crop window would be too small to aim.
 *
 * ## What it does, and what it refuses to do
 *
 * The user drags the **picture** under a fixed window — the OBS and photo-editor convention, because moving a picture
 * under a frame is one gesture, whereas dragging four handles is four and cannot be done one-handed. The window's
 * shape follows the layer's box, so what is framed is what will fill it. Pinch is not used, deliberately: the canvas
 * already owns pinch, and a second meaning for it in a modal is a gesture that does the wrong thing in the wrong
 * place. Zoom is two explicit buttons instead.
 *
 * Nothing here writes to the model until Confirm. Cancel is therefore lossless, including for a live share whose
 * frames keep arriving behind this screen.
 */
@Composable
internal fun SourceCropSheet(
    layerTitle: String,
    /** The source picture, at whatever resolution is available. */
    bitmap: ImageBitmap?,
    sourceAspect: Float,
    /** The shapes that will present this picture, so the window can be framed to one. */
    boxAspect: Float,
    initial: SourceFraming,
    onConfirm: (SourceFraming) -> Unit,
    onCancel: () -> Unit
) {
    val plate = LocalArcPlate.current
    var framing by remember { mutableStateOf(initial) }
    var zoom by remember { mutableFloatStateOf(initial.zoom) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(plate.clayCanvasTop)
            .padding(horizontal = 14.compactSpace, vertical = 10.compactSpace),
        verticalArrangement = Arrangement.spacedBy(9.compactSpace)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillIconBadge(icon = Icons.Outlined.Crop, clayTint = plate.tinted(TintHue.MINT), size = 28.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 9.compactSpace)
            ) {
                Text(
                    text = "Frame ${layerTitle.ifBlank { "source" }}",
                    fontSize = 14.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plate.textPrimary,
                    maxLines = 1
                )
                Text(
                    text = "Drag the picture under the window. Only what is inside it is broadcast.",
                    fontSize = 10.compactSp,
                    lineHeight = 13.compactLineSp,
                    color = plate.textSecondary
                )
            }
            NeuIconButton(
                onClick = onCancel,
                icon = Icons.Outlined.Close,
                size = 30.dp,
                contentDescription = "Cancel framing"
            )
        }

        // The picture and its window. The window's shape is the box's, so the framed region is exactly what the
        // frame will show once it is fitted — a window of any other shape would show the user one framing and
        // broadcast another.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.compactCorner))
                .background(Color.Black)
        ) {
            if (bitmap == null) {
                Text(
                    text = "No picture yet.\nStart the share, then frame it.",
                    fontSize = 11.compactSp,
                    lineHeight = 15.compactLineSp,
                    textAlign = TextAlign.Center,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(18.compactSpace)
                )
            } else {
                CropStage(
                    bitmap = bitmap,
                    sourceAspect = sourceAspect,
                    boxAspect = boxAspect,
                    framing = framing,
                    onDrag = { dx, dy -> framing = nudge(framing, dx, dy) }
                )
            }
        }

        // Zoom, as two buttons and a readout. An explicit control rather than a gesture, so the framing a user
        // reaches is one they can reproduce and cannot trigger by accident.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
        ) {
            NeuRaisedSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.compactCorner),
                cornerRadius = 12.dp,
                clayTint = plate.tinted(TintHue.LAVENDER).pale(0.5f, plate.isDark),
                onClick = {
                    zoom = (zoom / 1.35f).coerceAtLeast(1f)
                    framing = framing.zoomedTo(zoom)
                }
            ) {
                Text(
                    text = "−  ZOOM",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.compactSpace),
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    color = plate.textPrimary
                )
            }
            Text(
                text = "${(zoom * 100).roundToInt()}%",
                fontSize = 11.compactSp,
                fontWeight = FontWeight.ExtraBold,
                color = plate.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(52.dp)
            )
            NeuRaisedSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.compactCorner),
                cornerRadius = 12.dp,
                clayTint = plate.tinted(TintHue.MINT).pale(0.4f, plate.isDark),
                onClick = {
                    zoom = (zoom * 1.35f).coerceAtMost(1f / SourceCrop.MIN_SPAN)
                    framing = framing.zoomedTo(zoom)
                }
            ) {
                Text(
                    text = "ZOOM  +",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.compactSpace),
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    color = plate.textPrimary
                )
            }
        }

        // The framing in the units the data uses, so a user can see that this is a real window on their picture and
        // not a zoom applied to the whole source.
        Text(
            text = "Window ${(framing.crop.width * 100).roundToInt()}% × ${(framing.crop.height * 100).roundToInt()}% " +
                "of the source · presents ${presentedLabel(framing, sourceAspect)}",
            fontSize = 9.compactSp,
            color = plate.textSecondary
        )

        Row(horizontalArrangement = Arrangement.spacedBy(7.compactSpace)) {
            NeuRaisedSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(13.compactCorner),
                cornerRadius = 13.dp,
                clayTint = plate.tinted(TintHue.LAVENDER).pale(0.5f, plate.isDark),
                onClick = {
                    framing = SourceFraming.WHOLE
                    zoom = 1f
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.compactSpace),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = null,
                        tint = plate.textPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "RESET",
                        fontSize = 9.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary,
                        modifier = Modifier.padding(start = 5.compactSpace)
                    )
                }
            }
            NeuRaisedSurface(
                modifier = Modifier.weight(1.2f),
                shape = RoundedCornerShape(13.compactCorner),
                cornerRadius = 13.dp,
                elevation = 5.dp,
                clayTint = plate.tinted(TintHue.MINT),
                onClick = { onConfirm(SourceFraming(framing.crop.sanitized())) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.compactSpace),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = plate.tinted(TintHue.MINT).contentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "USE THIS FRAMING",
                        fontSize = 9.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.tinted(TintHue.MINT).contentColor,
                        modifier = Modifier.padding(start = 5.compactSpace)
                    )
                }
            }
        }
    }
}

/**
 * The picture with a fixed window drawn over it.
 *
 * The picture is laid out at the window's shape (blown up by the zoom and offset by the crop), so the window shows
 * the cropped region at the largest size that fits the stage. That is the same algebra `FramedPicture` uses on the
 * canvas and `SceneCompositor` uses on the stream: placement = FitMath, then the crop scales the bitmap up and
 * offsets it. Three renderers, one formula, so this screen cannot lie about what the other two will do.
 */
@Composable
private fun CropStage(
    bitmap: ImageBitmap,
    sourceAspect: Float,
    boxAspect: Float,
    framing: SourceFraming,
    onDrag: (Float, Float) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // The window: as large as the stage allows, at the box's own shape.
        val stageAspect = constraints.maxWidth.toFloat() / constraints.maxHeight.coerceAtLeast(1)
        val windowWidth = if (boxAspect >= stageAspect) {
            constraints.maxWidth.toFloat()
        } else {
            constraints.maxHeight.toFloat() * boxAspect
        }
        val windowHeight = windowWidth / boxAspect

        val crop = framing.crop
        // The whole picture, drawn so that its cropped region exactly fills the window.
        val drawnWidth = windowWidth / crop.width
        val drawnHeight = drawnWidth / sourceAspect
        val offsetX = -crop.left * drawnWidth
        val offsetY = -crop.top * drawnHeight
        val dragScaleX = drawnWidth.coerceAtLeast(1f)
        val dragScaleY = drawnHeight.coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .size(
                    width = with(LocalDensity.current) { windowWidth.toDp() },
                    height = with(LocalDensity.current) { windowHeight.toDp() }
                )
                .clip(RoundedCornerShape(8.compactCorner))
                .background(Color.Black)
                .pointerInput(framing, drawnWidth, drawnHeight) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        // Dragging the picture right reveals what is further left, so the window moves the other way.
                        onDrag(-drag.x / dragScaleX, -drag.y / dragScaleY)
                    }
                }
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "Source picture",
                contentScale = ContentScale.FillBounds,
                alignment = Alignment.TopStart,
                filterQuality = FilterQuality.Low,
                modifier = Modifier
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .size(
                        width = with(LocalDensity.current) { drawnWidth.toDp() },
                        height = with(LocalDensity.current) { drawnHeight.toDp() }
                    )
            )
            // The window itself: a bright hairline plus the thirds, so the framing can be judged against the
            // same grid the canvas uses.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        drawContent()
                        val w = size.width
                        val h = size.height
                        val stroke = 1.5.dp.toPx()
                        drawRect(
                            color = Color.White.copy(alpha = 0.85f),
                            size = Size(w, h),
                            style = Stroke(stroke)
                        )
                        val thin = 0.6.dp.toPx()
                        for (i in 1..2) {
                            val x = w * i / 3f
                            drawLine(
                                color = Color.White.copy(alpha = 0.28f),
                                start = Offset(x, 0f),
                                end = Offset(x, h),
                                strokeWidth = thin
                            )
                            val y = h * i / 3f
                            drawLine(
                                color = Color.White.copy(alpha = 0.28f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = thin
                            )
                        }
                    }
            )
        }

        // A source can be dragged almost to nothing, and a window of a fraction of a pixel cannot be aimed at.
        if (windowWidth < 24f || windowHeight < 24f) {
            Text(
                text = "This source's box is too small to frame. Resize it on the canvas first.",
                fontSize = 10.compactSp,
                lineHeight = 13.compactLineSp,
                textAlign = TextAlign.Center,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.compactSpace)
            )
        }
    }
}

/** Moves the framing's window by a fraction of the source, keeping its size. */
private fun nudge(framing: SourceFraming, dx: Float, dy: Float): SourceFraming =
    framing.pannedTo(framing.crop.centreX + dx, framing.crop.centreY + dy)

/** "landscape 2.4:1" — what the crop does to the picture's shape, in words the user can check. */
private fun presentedLabel(framing: SourceFraming, sourceAspect: Float): String {
    val a = framing.crop.aspect * sourceAspect
    if (!a.isFinite() || a <= 0f) return "—"
    val shape = if (a >= 1.15f) "landscape" else if (a <= 0.87f) "portrait" else "square"
    val ratio = if (a >= 1f) a else 1f / a
    return "$shape ${String.format(java.util.Locale.US, "%.2f", ratio)}:1"
}

/**
 * The picture a source has right now, for the framing screen.
 *
 * A live share uses the registry's own frame — the framing screen is a view of the same picture, and copying it would
 * stall the producer for no benefit. A file-backed source is decoded and cached by `BroadcastSceneHolder`, the same
 * cache the broadcast renders from, so framing shows the exact bitmap that will be broadcast rather than a second
 * decode that could differ in scale. The call is non-blocking: the holder returns null until its background decode
 * finishes, and this composable waits one frame for it to appear.
 */
@Composable
internal fun rememberMediaForFraming(layer: SceneLayer): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember(layer.id, layer.mediaUri, layer.cameraFacing) {
        mutableStateOf(currentScreenFrame())
    }
    LaunchedEffect(layer.id, layer.mediaUri, layer.kind, layer.cameraFacing) {
        if (layer.kind == SceneSourceKind.SCREEN) {
            // Follows the live frame, but does not copy it: a new frame replaces the old reference.
            while (true) {
                bitmap = currentScreenFrame()
                kotlinx.coroutines.delay(250)
                if (ScreenCaptureRegistry.frame.value == null && bitmap != null) bitmap = null
            }
        } else if (layer.kind == SceneSourceKind.CAMERA) {
            while (true) {
                bitmap = CameraCaptureProvider.frameState(layer.cameraFacing).value?.bitmap?.asImageBitmap()
                kotlinx.coroutines.delay(100)
            }
        } else {
            BroadcastSceneHolder.install(context.applicationContext)
            val uri = layer.mediaUri
            if (uri == null) {
                bitmap = null
                return@LaunchedEffect
            }
            // The holder decodes off the render thread; poll its cache briefly, which is bounded and cheap.
            repeat(40) {
                val decoded = BroadcastSceneHolder.mediaForFraming(uri)
                if (decoded != null) {
                    bitmap = decoded.asImageBitmap()
                    return@LaunchedEffect
                }
                kotlinx.coroutines.delay(50)
            }
        }
    }
    return bitmap
}

private fun currentScreenFrame(): ImageBitmap? =
    ScreenCaptureRegistry.frame.value?.bitmap?.asImageBitmap()
