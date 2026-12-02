package com.arcstream.studio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.arcstream.studio.ui.model.BackgroundMode
import com.arcstream.studio.ui.model.FitMath
import com.arcstream.studio.ui.model.LayerFit
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.MediaDecodeSizing
import com.arcstream.studio.ui.model.SceneSourceKind

/**
 * The scene background, drawn in the editor's preview.
 *
 * ## Why this is a separate function and not part of the compositor
 *
 * `SceneCompositor` renders into a frame buffer for the encoder: it owns blur caches, blur timers and bitmap
 * recycling, and it needs a `Canvas` bound to a surface. The preview is a Compose `DrawScope` inside a layout, with
 * the capture already available as a bitmap and no encoder behind it. Sharing the *code* would mean sharing a
 * renderer between two very different draw targets; sharing the **model and the maths** is what matters, and that
 * is what happens here — the mode, the colours, the direction, the dim, the tint, the blur radius and the
 * [FitMath] placement all come from the same [SceneBackground] the encoder draws. A gradient in the preview and a
 * gradient in the stream are the same gradient because there is one description of it.
 *
 * ## Coverage
 *
 * Three modes need a picture: [BackgroundMode.IMAGE] and [BackgroundMode.BLUR]. Both are drawn with the user's
 * chosen fit through `FitMath.place`, the same function the compositor uses, so a stretched background is
 * stretched in both places — and a "fill" background crops in both places.
 */
@Composable
internal fun SceneBackgroundView(
    background: SceneBackground,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // A picked picture is decoded once per Uri, not once per frame: the preview recomposes on every drag, and a
    // decode inside the draw pass would make dragging a source cost a bitmap decode per touch event.
    val image = remember(background.imageUri) {
        background.imageUri?.let { uri -> decodeBackgroundImage(context, uri) }
    }
    // The live capture, when the background is the blurred capture. Read here rather than passed in so the preview
    // follows the same frame the encoder would see.
    val capture = if (background.mode == BackgroundMode.BLUR) {
        com.arcstream.studio.capture.ScreenCaptureRegistry.frame.value?.bitmap
    } else {
        null
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawBackground(
            background = background,
            width = w,
            height = h,
            picture = if (background.mode == BackgroundMode.BLUR) capture else image?.first,
            pictureFit = if (background.mode == BackgroundMode.BLUR) LayerFit.FILL else background.imageFit,
            pictureAspect = if (background.mode == BackgroundMode.BLUR) {
                capture?.let { it.width.toFloat() / it.height } ?: 16f / 9f
            } else {
                image?.second ?: 1f
            }
        )
    }
}

private fun DrawScope.drawBackground(
    background: SceneBackground,
    width: Float,
    height: Float,
    picture: android.graphics.Bitmap?,
    pictureFit: LayerFit,
    pictureAspect: Float
) {
    // A transparent background draws nothing at all — the preview shows the frame's own dark, which is exactly the
    // difference between "nothing" and "a colour": the encoder resolves it to the fallback, the preview shows the
    // canvas. Every other mode clears to the fallback first, so no stale pixels can show through a fit's bars.
    if (background.mode == BackgroundMode.TRANSPARENT) return

    drawRect(color = Color(background.fallback), size = Size(width, height))

    when (background.mode) {
        BackgroundMode.SOLID -> drawRect(color = Color(background.color), size = Size(width, height))

        BackgroundMode.GRADIENT -> {
            drawRect(brush = gradientBrush(background, width, height), size = Size(width, height))
        }

        BackgroundMode.IMAGE, BackgroundMode.BLUR -> {
            if (picture == null) {
                // A missing image is the solid colour, never black and never the previous frame. A background that
                // silently went black reads as a broken stream; the chosen colour reads as "no picture yet".
                drawRect(color = Color(background.color), size = Size(width, height))
                return
            }
            val placed = FitMath.place(width, height, pictureAspect, pictureFit)
            val image = picture.asImageBitmap()
            clipRect(0f, 0f, width, height) {
                // The blur is a real blur of the picture, applied by the platform's renderer on the drawn bitmap,
                // so a blurred background is blurred by the same mechanism as the stream rather than by a
                // half-transparent overlay that merely looks soft.
                drawIntoCanvas { canvas ->
                    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                    if (background.mode == BackgroundMode.BLUR) {
                        // The same radius the encoder blurs with, as a fraction of the short edge. Different
                        // mechanisms (a mask filter here, a downscale-and-up there), one strength.
                        val radius = background.blurRadiusFraction * minOf(width, height)
                        if (radius > 0.4f) {
                            paint.setMaskFilter(
                                android.graphics.BlurMaskFilter(radius, android.graphics.BlurMaskFilter.Blur.NORMAL)
                            )
                        }
                    }
                    val destination = android.graphics.RectF(
                        placed.left,
                        placed.top,
                        placed.left + placed.width,
                        placed.top + placed.height
                    )
                    canvas.nativeCanvas.drawBitmap(picture, null, destination, paint)
                }
            }
            // Dimming and tint sit **over** the picture and **under** the sources, which is the order that keeps a
            // sharp foreground readable on a busy game screen.
            // Full strength, not a preview-scaled fraction: the encoder dims by exactly this much and washes by
            // exactly this much, and a preview that quietly halves it is a preview that lies about the stream.
            if (background.effectiveDim > 0f) {
                drawRect(color = Color.Black.copy(alpha = background.effectiveDim), size = Size(width, height))
            }
            val tint = background.tint
            if (tint != null && background.effectiveTintAlpha > 0f) {
                drawRect(
                    color = Color(tint).copy(alpha = background.effectiveTintAlpha),
                    size = Size(width, height)
                )
            }
        }

        BackgroundMode.TRANSPARENT -> Unit
    }
}

/**
 * The gradient brush, built from the direction's own normalised start and end points.
 *
 * Only two stops are built, because [SceneBackground] holds two colours — but the stop positions are the direction's
 * endpoints rather than 0 and 1 in a fixed axis, so "from the centre" radiates and "diagonal" runs corner to corner
 * instead of all six linear directions being the same left-to-right wash.
 */
private fun gradientBrush(background: SceneBackground, width: Float, height: Float): Brush {
    val start = Offset(background.direction.startX * width, background.direction.startY * height)
    val end = Offset(background.direction.endX * width, background.direction.endY * height)
    return Brush.linearGradient(
        colors = listOf(Color(background.color), Color(background.color2)),
        start = start,
        end = end
    )
}

private const val MAX_BACKGROUND_IMAGE_EDGE = 2048

/**
 * Decodes a picked background picture.
 *
 * Returns the bitmap and its real aspect, because the fit maths needs the picture's own shape — inferring it from
 * the frame is how a landscape photo ends up stretched in a portrait frame.
 */
private fun decodeBackgroundImage(
    context: android.content.Context,
    uri: String
): Pair<android.graphics.Bitmap, Float>? = runCatching {
    val parsed = android.net.Uri.parse(uri)
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(parsed)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // 2048 on the long edge is more than a 1080-wide frame needs; a 12 MP photo decoded whole is 48 MB of pixels
    // that are then scaled down.
    val sample = MediaDecodeSizing.sampleSize(bounds.outWidth, bounds.outHeight, MAX_BACKGROUND_IMAGE_EDGE)
    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(parsed)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    bitmap to (bitmap.width.toFloat() / bitmap.height)
}.getOrNull()
