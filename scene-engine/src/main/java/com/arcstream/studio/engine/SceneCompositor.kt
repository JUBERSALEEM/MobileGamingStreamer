package com.arcstream.studio.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.arcstream.studio.ui.model.BackgroundMode
import com.arcstream.studio.ui.model.FitMath
import com.arcstream.studio.ui.model.GradientDirection
import com.arcstream.studio.ui.model.LayerFit
import com.arcstream.studio.ui.model.RenderedLayer
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.SceneRenderPlan

/**
 * What a source looks like to the compositor.
 *
 * The renderer does not know about MediaProjection, gallery Uris or decoders: it asks for a bitmap and is
 * given one, or null. That is what lets the same renderer draw a live share, an imported photo and a test
 * fixture, and it is why the whole compositor is testable without a device.
 */
interface SourceImageProvider {
    /**
     * The picture for this layer, at whatever resolution is available.
     *
     * Called once per layer per frame. Implementations must be cheap to call — the capture registry returns
     * a reference it already holds; an image source returns a decoded bitmap it caches.
     */
    fun imageFor(layer: RenderedLayer): Bitmap?

    /**
     * The picture for the **background** when the mode needs the capture.
     *
     * Separate from [imageFor] because a blurred background may use a source the user has also placed as a
     * foreground layer, and it must be able to ask for it without depending on that layer's box.
     */
    fun backgroundImage(background: SceneBackground): Bitmap?
}

/**
 * The headless scene compositor.
 *
 * ## What it is
 *
 * A renderer with no UI in it. Given a [SceneRenderPlan] and a [Canvas] — the encoder's input surface, an
 * offscreen bitmap, or a preview surface — it draws one complete broadcast frame: background first, then
 * every visible source in z-order, each through its transform, fit mode and rotation.
 *
 * ## Why it is a separate implementation from the editor
 *
 * The editor's Compose canvas is a *view*: it must also draw selection frames, grips, guides and zoom, and it
 * composes only what is on screen. This renders a **frame**: no chrome, no viewport, exactly the output size.
 * They do not duplicate the transforms — both consume [SceneRenderPlan], whose fractions-to-pixels conversion
 * and [FitMath] are the single authority. The editor cannot drift from the broadcast because it does not
 * compute geometry of its own.
 *
 * ## Why Canvas and not OpenGL
 *
 * The sources are a downscaled 1440px capture frame, a few decoded bitmaps and text. Skia draws all of those
 * on the GPU when the target is a hardware canvas (which the encoder's input surface is), applies bitmap
 * shaders for fit/fill, matrix transforms for rotation and blur for the background — all hardware
 * accelerated — with no EGL context, framebuffer or texture lifecycle to get wrong. At 1080p30 this is
 * comfortably inside budget; a GL pipeline would add a whole failure surface for no measurable gain at these
 * sizes and source counts. The decision is revisited in the report with measurements.
 */
class SceneCompositor(
    private val provider: SourceImageProvider
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val clearPaint = Paint().apply {
        // SRC, not the default SRC_OVER: the frame must be exactly this scene, including where the
        // background is transparent. Compositing over whatever was in the buffer would leak the previous
        // frame into this one wherever the scene does not cover.
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    /** Blur cache: the expensive part of a blurred background, keyed by what would change it. */
    private var blurredBackground: Bitmap? = null
    private var blurredKey: Long = 0L

    private val frameRect = RectF()
    private val layerRect = RectF()

    /**
     * Draws one frame.
     *
     * [canvas] is expected to be the encoder's input surface (hardware accelerated) or an offscreen bitmap
     * for tests and thumbnails. The caller owns its lifecycle; nothing here retains it.
     */
    fun render(canvas: Canvas, plan: SceneRenderPlan) {
        canvas.save()
        canvas.clipRect(0f, 0f, plan.width.toFloat(), plan.height.toFloat())

        drawBackground(canvas, plan)

        // Sources, back to front. The plan's order is the model's order, which is the compositor's own
        // convention: the last source is on top. Nothing is sorted here — sorting would be a second opinion.
        plan.layers.forEach { layer -> drawLayer(canvas, layer) }

        canvas.restore()
    }

    /**
     * Draws a scene as a **layer of a switch**: the same rendering, at a given opacity.
     *
     * This is how a transition is composited without a second renderer and without an offscreen buffer. The whole
     * frame — background, every source in z-order — is drawn into a save layer with an alpha, so a dissolve costs one
     * extra layer allocation for the duration of the switch and nothing at all afterwards. Drawing scene A, then
     * scene B over it at rising alpha, is exactly a cross-fade: B's transparent background lets A show through only
     * where B is itself transparent, which is why a solid-background scene replaces rather than mixes.
     *
     * [clearToBlack] paints an opaque black field first. That is the fade through black: without it, "fade to black"
     * would actually be "fade to whatever the previous frame left in the buffer".
     */
    fun renderOverlay(
        canvas: Canvas,
        plan: SceneRenderPlan,
        alpha: Float,
        clearToBlack: Boolean
    ) {
        val a = alpha.coerceIn(0f, 1f)
        canvas.save()
        canvas.clipRect(0f, 0f, plan.width.toFloat(), plan.height.toFloat())
        if (clearToBlack) {
            clearPaint.color = Color.BLACK
            clearPaint.alpha = 255
            clearPaint.xfermode = null
            // The four-float overload: `RectF.set` returns Unit, and passing its result to `drawRect` is the kind of
            // thing that reads as a method chain and is not one.
            canvas.drawRect(0f, 0f, plan.width.toFloat(), plan.height.toFloat(), clearPaint)
            clearPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        // Nothing to draw at zero alpha, and a save layer for nothing is a full-frame allocation per frame.
        if (a <= 0.001f) {
            canvas.restore()
            return
        }
        val layer = canvas.saveLayerAlpha(
            0f, 0f, plan.width.toFloat(), plan.height.toFloat(),
            (a * 255f).toInt().coerceIn(0, 255)
        )
        drawBackground(canvas, plan)
        plan.layers.forEach { layerPlan -> drawLayer(canvas, layerPlan) }
        canvas.restoreToCount(layer)
        canvas.restore()
    }

    // ------------------------------------------------------------------ background

    private fun drawBackground(canvas: Canvas, plan: SceneRenderPlan) {
        val bg = plan.background
        val w = plan.width.toFloat()
        val h = plan.height.toFloat()
        frameRect.set(0f, 0f, w, h)

        // A transparent background is drawn as **nothing**, then resolved to its fallback so the encoder
        // never receives an undefined alpha. H.264 over RTMP has no alpha channel, so "transparent" must
        // become a colour before the frame leaves — and it must be the colour the user chose, not whatever
        // the buffer happened to contain.
        if (bg.mode == BackgroundMode.TRANSPARENT) {
            clearPaint.color = bg.fallback.toInt()
            canvas.drawRect(frameRect, clearPaint)
            return
        }

        // Clear to the fallback first, so any area a later pass does not paint is defined rather than stale.
        clearPaint.color = bg.fallback.toInt()
        canvas.drawRect(frameRect, clearPaint)

        when (bg.mode) {
            BackgroundMode.SOLID -> {
                clearPaint.color = bg.color.toInt()
                canvas.drawRect(frameRect, clearPaint)
            }

            BackgroundMode.GRADIENT -> drawGradient(canvas, bg, w, h)

            BackgroundMode.IMAGE -> {
                val image = provider.backgroundImage(bg)
                if (image == null) {
                    // The chosen picture is gone (moved, deleted, permission lost). Say nothing on the
                    // stream — a frame with a missing file must still broadcast — but fall back to the
                    // solid colour rather than to black.
                    clearPaint.color = bg.color.toInt()
                    canvas.drawRect(frameRect, clearPaint)
                } else {
                    drawImageBackground(canvas, bg, image, w, h)
                }
            }

            BackgroundMode.BLUR -> drawBlurredCapture(canvas, bg, plan, w, h)

            BackgroundMode.TRANSPARENT -> Unit
        }
    }

    private fun drawGradient(canvas: Canvas, bg: SceneBackground, w: Float, h: Float) {
        val dir = bg.direction
        // A two-stop linear ramp across the frame's own box. Dithering is on in the paint because a large
        // smooth ramp in 8-bit colour bands visibly at 1080p.
        val start = Pair(dir.startX * w, dir.startY * h)
        val end = Pair(dir.endX * w, dir.endY * h)
        paint.shader = LinearGradient(
            start.first, start.second, end.first, end.second,
            intArrayOf(bg.color.toInt(), bg.color2.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        paint.alpha = 255
        canvas.drawRect(frameRect, paint)
        paint.shader = null
    }

    private fun drawImageBackground(canvas: Canvas, bg: SceneBackground, image: Bitmap, w: Float, h: Float) {
        val fitRect = FitMath.place(w, h, image.width.toFloat() / image.height, bg.imageFit)
        imagePaint.alpha = 255
        imagePaint.shader = null
        canvas.save()
        canvas.clipRect(frameRect)
        canvas.drawBitmap(
            image,
            Rect(0, 0, image.width, image.height),
            RectF(fitRect.left, fitRect.top, fitRect.left + fitRect.width, fitRect.top + fitRect.height),
            imagePaint
        )
        canvas.restore()
        applyDimAndTint(canvas, bg, w, h)
    }

    /**
     * The broadcast pattern: the capture, scaled to **cover** the frame, blurred, dimmed.
     *
     * The blur is the expensive pass, so it is cached. Three things can change it — the source content, the
     * blur strength and the frame size — and they are combined into one key. Reusing the blurred bitmap
     * between frames is what keeps this affordable: at 30 fps, blurring a 1080p cover every frame is a
     * guaranteed way to starve the encoder.
     *
     * The cache is refreshed on a **time** budget rather than every frame: a blurred background is by
     * definition out of focus, so it does not need to track the game at 30 fps. See [BLUR_REFRESH_MS].
     */
    private fun drawBlurredCapture(canvas: Canvas, bg: SceneBackground, plan: SceneRenderPlan, w: Float, h: Float) {
        val capture = provider.backgroundImage(bg)
        if (capture == null) {
            clearPaint.color = bg.color.toInt()
            canvas.drawRect(frameRect, clearPaint)
            return
        }

        val now = System.currentTimeMillis()
        // Capture Bitmap identities change on every delivered frame. Key only on the blur configuration and output
        // geometry, then let BLUR_REFRESH_MS sample moving content at a bounded rate instead of blurring 30 frames/s.
        val key = (bg.blur * 1000).toLong() xor
            (w.toLong() shl 8) xor h.toLong()
        val cached = blurredBackground
        val stale = cached == null || cached.isRecycled || blurredKey != key ||
            now - lastBlurAt > BLUR_REFRESH_MS

        if (stale) {
            val fresh = blurCover(capture, w, h, bg.blur)
            if (fresh != null) {
                if (cached !== fresh && cached != null && !cached.isRecycled) cached.recycle()
                blurredBackground = fresh
                blurredKey = key
                lastBlurAt = now
            }
        }

        val drawn = blurredBackground
        if (drawn == null || drawn.isRecycled) {
            clearPaint.color = bg.color.toInt()
            canvas.drawRect(frameRect, clearPaint)
            return
        }
        canvas.drawBitmap(drawn, null, frameRect, imagePaint)
        applyDimAndTint(canvas, bg, w, h)
    }

    private var lastBlurAt = 0L

    /**
     * Scales the capture to cover [w]×[h] and blurs it, at a **reduced** resolution.
     *
     * Downsampling before blurring is what makes this affordable: a 1/4-scale surface is 1/16 the pixels,
     * and a background that is about to be blurred cannot need more than that. The result is upscaled by the
     * draw, which is invisible because the content is soft by design.
     */
    private fun blurCover(source: Bitmap, w: Float, h: Float, strength: Float): Bitmap? {
        if (w < 2f || h < 2f || source.width < 2 || source.height < 2) return null
        val scale = 0.25f
        val outW = (w * scale).toInt().coerceAtLeast(2)
        val outH = (h * scale).toInt().coerceAtLeast(2)
        return runCatching {
            val cover = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val c = Canvas(cover)
            // Cover: fill the surface, cropping the overflow evenly (the shader does the cropping).
            val srcAspect = source.width.toFloat() / source.height
            val dstAspect = outW.toFloat() / outH
            val srcRect = if (srcAspect > dstAspect) {
                // Wider than the destination: crop the left and right.
                val croppedWidth = (source.height * dstAspect).toInt().coerceAtLeast(2)
                val inset = (source.width - croppedWidth) / 2
                Rect(inset, 0, inset + croppedWidth, source.height)
            } else {
                val croppedHeight = (source.width / dstAspect).toInt().coerceAtLeast(2)
                val inset = (source.height - croppedHeight) / 2
                Rect(0, inset, source.width, inset + croppedHeight)
            }
            val fill = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            c.drawBitmap(source, srcRect, RectF(0f, 0f, outW.toFloat(), outH.toFloat()), fill)
            c.setBitmap(null)

            // The blur radius is a fraction of the short edge, and the fraction comes from the model, so the editor's
            // background and the broadcast's are the same blur rather than two that happen to look similar.
            // The radius in *output* pixels, downscaled by the same 0.25 the surface was, so the blur looks identical
            // to the preview's blur of the drawn bitmap rather than twice as weak.
            val radius = (minOf(w, h) * SceneBackground().copy(blur = strength.coerceIn(0f, 1f)).blurRadiusFraction * scale)
                .coerceIn(0.5f, 24f)
            blur(cover, radius)
        }.getOrNull()
    }

    /**
     * Box blur, applied as a scaled-down-and-up draw with edge clamping.
     *
     * A real Gaussian at this size is a per-pixel kernel in Kotlin and would not hold 30 fps. Drawing the
     * bitmap into a smaller surface and back is a triangular-kernel blur that Skia performs with hardware
     * filtering — visually equivalent at these radii, and effectively free. The radius controls the
     * intermediate scale.
     */
    private fun blur(source: Bitmap, radius: Float): Bitmap {
        val w = source.width
        val h = source.height
        val downscale = (1f / (1f + radius / 4f)).coerceIn(0.1f, 0.9f)
        val smallW = (w * downscale).toInt().coerceAtLeast(2)
        val smallH = (h * downscale).toInt().coerceAtLeast(2)

        val small = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        val sc = Canvas(small)
        sc.drawBitmap(source, Rect(0, 0, w, h), RectF(0f, 0f, smallW.toFloat(), smallH.toFloat()), imagePaint)
        sc.setBitmap(null)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        oc.drawBitmap(small, Rect(0, 0, smallW, smallH), RectF(0f, 0f, w.toFloat(), h.toFloat()), imagePaint)
        oc.setBitmap(null)
        if (!small.isRecycled) small.recycle()
        source.recycle()
        return out
    }

    /** Dimming and the optional colour wash, over whatever ground was drawn. */
    private fun applyDimAndTint(canvas: Canvas, bg: SceneBackground, w: Float, h: Float) {
        val dim = bg.effectiveDim
        if (dim > 0f) {
            clearPaint.color = Color.BLACK
            clearPaint.alpha = (dim * 255).toInt()
            clearPaint.xfermode = null
            canvas.drawRect(frameRect, clearPaint)
            clearPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        val tint = bg.tint
        if (tint != null && bg.effectiveTintAlpha > 0f) {
            val t = Paint()
            t.color = tint.toInt()
            t.alpha = (bg.effectiveTintAlpha * 255).toInt()
            canvas.drawRect(frameRect, t)
        }
    }

    // ------------------------------------------------------------------ layers

    /**
     * One source, through its transform.
     *
     * Order matters and is the same for every kind: clip to the box, rotate about the centre, place the picture
     * by its fit mode inside the box. Rotation therefore rotates the box and its content together — a rotation
     * never changes the source's dimensions, which is the behaviour the engine's rotation rule promises.
     */
    private fun drawLayer(canvas: Canvas, layer: RenderedLayer) {
        val image = provider.imageFor(layer) ?: return
        if (layer.width <= 0f || layer.height <= 0f) return
        if (image.isRecycled) return

        canvas.save()
        // The box is the clip: an overflowing FILL is cropped exactly to it, and a source pushed off the
        // frame is cropped by the frame's own clip. No second clip is needed for the canvas edge.
        layerRect.set(layer.left, layer.top, layer.right, layer.bottom)
        canvas.clipRect(layerRect)
        if (layer.rotation != 0f) {
            canvas.rotate(layer.rotation, layer.centreX, layer.centreY)
        }

        val placement = FitMath.place(
            boxWidth = layer.width,
            boxHeight = layer.height,
            contentAspect = layer.contentAspect,
            fit = layer.layer.fit
        )
        val dst = RectF(
            layer.left + placement.left,
            layer.top + placement.top,
            layer.left + placement.left + placement.width,
            layer.top + placement.top + placement.height
        )
        // The source rectangle is the **cropped window**, not the whole bitmap. This is the one line that makes a
        // crop real on the broadcast: cropping a phone display down to its game band and fitting that into the box
        // draws only the band, so the game is drawn at the box's full size instead of the whole display being
        // shrunk to make room for HUD and letterbox the viewer does not want.
        //
        // The window is taken in source pixels, from the same fractions the editor framed with, so preview and
        // stream crop identically. A rotated source rotates the cropped window with its box, which is what the
        // transform promises: rotation happens about the box's centre, after the picture is placed in it.
        val crop = layer.crop
        val src = if (crop.isWhole) {
            Rect(0, 0, image.width, image.height)
        } else {
            Rect(
                (crop.left * image.width).toInt().coerceIn(0, image.width - 1),
                (crop.top * image.height).toInt().coerceIn(0, image.height - 1),
                (crop.right * image.width).toInt().coerceIn(1, image.width),
                (crop.bottom * image.height).toInt().coerceIn(1, image.height)
            )
        }
        // A degenerate window (a 1-pixel strip from a corrupt file) would be a stretched line; skip it rather than
        // draw an artefact on the stream. `SourceCrop` clamps to 4 %, so this is defence, not the normal path.
        if (src.width() < 2 || src.height() < 2) {
            canvas.restore()
            return
        }
        bitmapPaint.alpha = 255
        canvas.drawBitmap(image, src, dst, bitmapPaint)
        canvas.restore()
    }

    /**
     * Releases what the compositor owns.
     *
     * Only the blur cache: source bitmaps belong to the provider, and the canvas belongs to the caller who
     * lent it. A renderer that recycled other people's bitmaps would be a use-after-free waiting to happen.
     */
    /**
     * Drops the cached blurred background.
     *
     * Only the bitmaps this compositor allocated are recycled. A decoded source image or a capture frame belongs to
     * whoever produced it, and recycling one here would leave a live source holding a recycled bitmap — a crash in
     * the middle of the next scene, far from the cause.
     */
    fun release() {
        blurredBackground?.let { if (!it.isRecycled) it.recycle() }
        blurredBackground = null
        blurredKey = 0L
        paint.shader = null
        bitmapPaint.shader = null
    }

    private companion object {
        /**
         * How often the blurred background is recomputed.
         *
         * 250 ms — four times a second for the out-of-focus layer while the sharp foreground runs at the full
         * frame rate. The blur is the single most expensive pass in the pipeline and it is, by definition,
         * not something the eye tracks.
         */
        const val BLUR_REFRESH_MS = 250L
    }
}
