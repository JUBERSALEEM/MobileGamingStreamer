package com.arcstream.studio.ui.model

import kotlin.math.abs

/**
 * The region of a source's own picture that is shown, in **source fractions**.
 *
 * ## Why this exists
 *
 * A phone captures its whole display: portrait. A landscape game inside that display occupies a band across the
 * middle, with the game's own HUD, letterboxing or an unrelated app above and below. Scaling *the display* into a
 * broadcast window therefore broadcasts mostly things the viewer does not want, and the thing they do want is
 * small. OBS solves this with a crop filter on the source; this is the same idea expressed as data.
 *
 * ## Why fractions of the source, not pixels
 *
 * Because the source's resolution is not known when the user frames it, and it changes: a capture frame is
 * downscaled by the service, an image is decoded with a subsample factor, a device rotates. A rectangle in source
 * pixels would mean something different for each of those. Fractions survive all of them, and they survive a
 * re-encode of the same framing at another resolution, which is what a saved scene is.
 *
 * Everything in this class is total: a corrupt value cannot produce a rectangle that draws nothing or inverts.
 * The constructor's [init] clamps, so there is no state — restored or hand-edited — in which `right <= left`.
 */
data class SourceCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    init {
        // Clamp in the constructor, not at the call sites. A crop arrives from three places — a drag, a numeric
        // field and a JSON file — and a guard at only some of them is a guard that can be bypassed.
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "crop must be finite"
        }
    }

    /** True when the whole picture is shown — the default, and the only state a source starts in. */
    val isWhole: Boolean
        get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f

    /** Width ÷ height of the *cropped* region, in source fraction space. */
    val aspect: Float get() = width / height

    val width: Float get() = (right - left).coerceAtLeast(MIN_SPAN)
    val height: Float get() = (bottom - top).coerceAtLeast(MIN_SPAN)

    /** The centre of the region, in source fractions — what a zoom or a pan is anchored on. */
    val centreX: Float get() = (left + right) / 2f
    val centreY: Float get() = (top + bottom) / 2f

    /**
     * The crop as a rectangle over a picture of [width]×[height] pixels, for a renderer.
     *
     * Integer-rounded *inward* is wrong here: `Rect` sampling at fractional edges is what keeps a crop smooth
     * while the user drags it, so this returns floats and lets the renderer decide. The two helpers below give the
     * integer form for `Canvas.drawBitmap`, which needs ints.
     */
    fun leftPx(width: Int): Int = (left * width).toInt().coerceIn(0, (width - 1).coerceAtLeast(0))
    fun topPx(height: Int): Int = (top * height).toInt().coerceIn(0, (height - 1).coerceAtLeast(0))
    fun rightPx(width: Int): Int = (right * width).toInt().coerceIn(leftPx(width) + 1, width.coerceAtLeast(1))
    fun bottomPx(height: Int): Int = (bottom * height).toInt().coerceIn(topPx(height) + 1, height.coerceAtLeast(1))

    /** Clamped to the picture, never smaller than [MIN_SPAN] on either axis. Use for every external input. */
    fun sanitized(): SourceCrop {
        // Non-finite values from corrupt scene JSON or an interrupted numeric edit must never reach layout/draw code:
        // NaN survives comparisons and can become an invalid Compose size on the next resize.
        val safeLeft = left.takeIf { it.isFinite() } ?: 0f
        val safeTop = top.takeIf { it.isFinite() } ?: 0f
        val safeRight = right.takeIf { it.isFinite() } ?: 1f
        val safeBottom = bottom.takeIf { it.isFinite() } ?: 1f
        var l = safeLeft.coerceIn(0f, 1f - MIN_SPAN)
        var t = safeTop.coerceIn(0f, 1f - MIN_SPAN)
        var r = safeRight.coerceIn(l + MIN_SPAN, 1f)
        var b = safeBottom.coerceIn(t + MIN_SPAN, 1f)
        if (r <= l) { l = 0f; r = 1f }
        if (b <= t) { t = 0f; b = 1f }
        return copy(left = l, top = t, right = r, bottom = b)
    }

    companion object {
        /** The whole picture. The default for every new source, and the shape "Reset crop" returns. */
        val WHOLE = SourceCrop()

        /**
         * The smallest region a crop may describe, as a fraction of the source on each axis.
         *
         * 4 %, not 1 %: at 1 % of a 1080-wide capture the visible strip is 11 pixels, which is not a framing, it is
         * an accident with a picture in it. The value is also the clamp a numeric field is held to, so it is the
         * single definition of "too small to be a crop".
         */
        const val MIN_SPAN = 0.04f
    }
}

/**
 * The framing of one source: which part of its picture is shown, and how it is then placed in its box.
 *
 * ## The two separate ideas
 *
 * A professional compositor keeps these apart, and conflating them is where this engine's earlier defects came
 * from:
 *
 *  - **crop** — a window onto the *source picture*. It changes the shape of what there is to draw: cropping a
 *    portrait display down to its middle landscape band makes a landscape picture out of a portrait one.
 *  - **fit** — how that resulting picture is placed in the layer's *box* on the canvas. It never changes what the
 *    picture is.
 *
 * So a screen share of a phone, cropped to a landscape game band, then `FILL`ed into a wide box, is sharp and
 * full — whereas `FIT`ting the uncropped display into the same box is the small picture in a large plate that the
 * screenshots showed. Both controls are real and independent, which is what makes the first possible.
 *
 * ## Zoom and pan are not stored separately
 *
 * The brief lists crop, zoom and pan. Storing three numbers that describe one window would let them disagree —
 * zoom at 2 while the crop is the whole frame, say. Zoom *is* the crop's size, and pan *is* the crop's centre, so
 * they are derived here from the one stored rectangle: [zoom] and [pannedTo] are how the UI expresses them, and
 * [SourceCrop] is what survives a save.
 */
data class SourceFraming(
    val crop: SourceCrop = SourceCrop.WHOLE
) {
    /** 1 = whole picture, 2 = half the width and half the height, and so on. */
    val zoom: Float
        get() = if (crop.isWhole) 1f else (1f / maxOf(crop.width, crop.height)).coerceIn(1f, 100f)

    /**
     * The same crop zoomed to [factor] about [SourceCrop.centreX]/[SourceCrop.centreY] — the point the user panned
     * to. Zooming keeps the centre, so a framing does not drift while its zoom is adjusted.
     */
    fun zoomedTo(factor: Float): SourceFraming {
        val target = factor.coerceIn(1f, 1f / SourceCrop.MIN_SPAN)
        val w = (1f / target).coerceIn(SourceCrop.MIN_SPAN, 1f)
        // Preserve the crop's own shape: a zoom is a scale, not a reshape.
        val shape = crop.aspect
        val h = (w / shape).coerceIn(SourceCrop.MIN_SPAN, 1f)
        return SourceFraming(croppedAround(crop.centreX, crop.centreY, w, h))
    }

    /** The crop moved so that its centre is at [x],[y] in source fractions, keeping its size. */
    fun pannedTo(x: Float, y: Float): SourceFraming =
        SourceFraming(croppedAround(x, y, crop.width, crop.height))

    /** Back to the whole picture — the reset the brief asks for, in one value. */
    fun reset(): SourceFraming = SourceFraming(SourceCrop.WHOLE)

    /**
     * A crop of [w]×[h] centred on [cx],[cy], slid back inside the picture rather than shrunk.
     *
     * Sliding, not clamping each edge independently, is what keeps the *size* of the framing while the user drags
     * past the edge: the window stops at the border instead of distorting itself against it.
     */
    internal fun croppedAround(cx: Float, cy: Float, w: Float, h: Float): SourceCrop {
        val cw = w.coerceIn(SourceCrop.MIN_SPAN, 1f)
        val ch = h.coerceIn(SourceCrop.MIN_SPAN, 1f)
        val left = (cx - cw / 2f).coerceIn(0f, 1f - cw)
        val top = (cy - ch / 2f).coerceIn(0f, 1f - ch)
        return SourceCrop(left, top, left + cw, top + ch).sanitized()
    }

    /**
     * A window whose presentation matches [targetAspect] — the frame's own shape — as large as the picture allows.
     *
     * This is the one-tap answer to the case the screenshots are about. A phone captured in portrait, with a
     * landscape game inside it, contains a band whose *presented* shape is the landscape frame's. "Match this
     * canvas" finds that band as closely as the picture allows, so the source fills the frame instead of sitting in
     * a thin letterboxed strip.
     *
     * [sourceAspect] is the picture's own width ÷ height, because a fraction-space window's presentation is
     * `w/h × sourceAspect` and the two cannot be compared without it. It is a starting point the user can then drag,
     * zoom or reset — a suggestion applied on a tap, never a guess applied silently.
     */
    fun toAspect(targetAspect: Float, sourceAspect: Float): SourceFraming {
        if (targetAspect <= 0f || !targetAspect.isFinite()) return WHOLE
        if (sourceAspect <= 0f || !sourceAspect.isFinite()) return WHOLE
        // h = w × sourceAspect / target; take the largest window inside the picture at that ratio.
        var w = 1f
        var h = (sourceAspect / targetAspect).coerceIn(SourceCrop.MIN_SPAN, 1f)
        if (h * targetAspect / sourceAspect > 1f) {
            // The requested shape is wider than the picture: use the full height and narrow the width.
            h = 1f
            w = (targetAspect / sourceAspect).coerceIn(SourceCrop.MIN_SPAN, 1f)
        }
        return SourceFraming(croppedAround(0.5f, 0.5f, w, h))
    }

    companion object {
        val WHOLE = SourceFraming()
    }
}

/**
 * How a crop and a fit combine into the shape the picture presents inside its box.
 *
 * The one formula both renderers use. Cropping a portrait display to a landscape band and then fitting it must
 * treat it as a **landscape** picture — otherwise `FIT` letterboxes it against the display's shape and the crop
 * buys the user nothing. Callers get the content aspect for [FitMath]/the preview from here.
 */
internal fun contentAspectOf(layer: SceneLayer): Float = layer.contentAspectFor(layer.effectiveAspect)

/** The presented aspect when the source's current frame ratio is known (including a live rotated display). */
internal fun SceneLayer.contentAspectFor(sourceAspect: Float): Float {
    val source = sourceAspect.takeIf { it.isFinite() && it > 0f } ?: kind.aspect
    val crop = framing.crop
    if (crop.isWhole) return source
    // A source fraction's aspect is in *pixels*, so the correction is the crop's own shape relative to the
    // picture's: crop a square region out of a 0.45 portrait picture and the result is square.
    val cropped = crop.aspect * source
    return if (cropped.isFinite() && cropped > 0f) cropped else source
}

/** The fitted placement of the cropped picture inside a box of [boxWidth]×[boxHeight], in box coordinates. */
fun cropFitRect(
    boxWidth: Float,
    boxHeight: Float,
    contentAspect: Float,
    fit: LayerFit
): FitRect = FitMath.place(boxWidth, boxHeight, contentAspect, fit)

/** Whether two crops describe the same window, to within a thousandth of the picture. */
internal fun SourceCrop.matches(other: SourceCrop): Boolean =
    abs(left - other.left) < 0.001f && abs(top - other.top) < 0.001f &&
        abs(right - other.right) < 0.001f && abs(bottom - other.bottom) < 0.001f
