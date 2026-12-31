package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode

/**
 * Stage 1: pure geometry for mapping ONE captured frame onto ONE
 * destination canvas.
 *
 * This is the mathematical core of the independent-output architecture
 * (Option C). It answers a single question for each destination:
 *
 *   given a source frame of `sourceWidth × sourceHeight`, exactly which
 *   rectangle of source pixels lands on which rectangle of the output
 *   canvas, and is any part of the canvas left empty?
 *
 * It is deliberately pure: no Android types, no EGL, no `Surface`, no
 * bitmap. That makes every rule here provable by unit test instead of by
 * looking at a phone. Phase 2 will feed the returned rectangles to a GL
 * vertex shader / viewport as two triangles; nothing in this file knows
 * or cares that a GL exists.
 *
 * ## Coordinate model
 *
 * All rectangles are in PIXELS, integer, top-left origin:
 *
 *   - **source** rectangle: an axis-aligned crop of the captured frame.
 *   - **destination** rectangle: where that crop is painted on the
 *     output canvas.
 *   - **fill** rectangle: the one part of the canvas that is NOT covered
 *     (empty space), or `ZERO_RECT` when the canvas is fully covered.
 *
 * Partial-pixel maths is kept internal (`Double`); the public result is
 * rounded with `edgeRound`, which is *edge-consistent*: a rectangle's
 * right/bottom edges are computed from its origin plus its size, so
 * adjacent geometry never leaves a one-pixel seam or double-paints a
 * column.
 *
 * ## The three scaling modes, stated exactly
 *
 * - [ScalingMode.FIT] — the whole source is visible and never distorted.
 *   Scale is `min(outW/srcW, outH/srcH)`, so the result is fully
 *   contained and may letterbox (bars) or pillarbox (side bars). The
 *   empty area is reported as `fill`.
 * - [ScalingMode.FILL] — the canvas is fully covered and never
 *   distorted. Scale is `max(outW/srcW, outH/srcH)`, so content is
 *   cropped on the overflowing axis. Centred; pan/tilt are not used.
 * - [ScalingMode.CROP] — identical geometry to FILL, but the crop window
 *   is steered by `cropPanPercent` / `cropTiltPercent`.
 *
 * There is no fourth "stretch" mode and there never will be: stretching
 * is the defect this file exists to prevent. A caller that wants a
 * distorted output cannot express it here.
 *
 * ## Orientation
 *
 * A portrait output is a genuine portrait canvas (`1080 × 1920`): the
 * `outWidth`/`outHeight` passed in come from
 * [com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile.dimensions],
 * which already transposes the dimensions. Nothing in this file rotates
 * a label or flips a flag — the canvas is simply taller than it is wide,
 * and the maths follows. A caller may additionally request a discrete
 * [rotationDegrees] of the source content (0/90/180/270) for cases where
 * the captured frame itself is physically sideways; that rotation is
 * applied to the *source* before fitting, and it transposes the source
 * extents in the maths rather than post-rotating an encoded stream.
 */
object OutputTransform {

    /** Quarter-turns supported for source content correction. */
    val SUPPORTED_ROTATIONS = listOf(0, 90, 180, 270)

    /**
     * Sanity ceiling for either axis. Not a device limit (the capability
     * probe owns that); it exists so a caller cannot ask for a
     * multi-gigapixel canvas and silently overflow integer maths.
     */
    const val MAX_DIMENSION = 8192

    /** A rectangle in pixels, top-left origin, non-negative extents. */
    data class Rect(val left: Int, val top: Int, val width: Int, val height: Int) {
        val right: Int get() = left + width
        val bottom: Int get() = top + height
        val isEmpty: Boolean get() = width <= 0 || height <= 0
        val area: Long get() = width.toLong() * height.toLong()

        companion object {
            val ZERO = Rect(0, 0, 0, 0)
        }
    }

    /**
     * A fully resolved placement for one output.
     *
     * @param sourceCrop the region of the captured frame that is used.
     * @param destination where that region is painted on the canvas.
     * @param fill the uncovered part of the canvas (`ZERO` when covered).
     * @param scale source pixels per destination pixel (1.0 = unscaled).
     * @param outputWidth canvas width actually used in this solution.
     * @param outputHeight canvas height actually used.
     * @param rotationDegrees the rotation applied to source content.
     * @param scaling the requested mode.
     */
    data class Placement(
        val sourceCrop: Rect,
        val destination: Rect,
        val fill: Rect,
        val scale: Double,
        val outputWidth: Int,
        val outputHeight: Int,
        val rotationDegrees: Int,
        val scaling: ScalingMode
    ) {
        /** True when the plan leaves visible bars somewhere on the canvas. */
        val letterboxed: Boolean get() = !fill.isEmpty
    }

    /** Why a request cannot be honoured. Never a silent fallback. */
    sealed interface Rejection {
        /** One user-facing sentence. Every rejection must supply one. */
        fun message(): String

        data class InvalidSource(val width: Int, val height: Int) : Rejection {
            override fun message(): String =
                "Captured frame size ${width}×${height} is not usable."
        }

        data class InvalidOutput(val width: Int, val height: Int) : Rejection {
            override fun message(): String =
                "Output size ${width}×${height} is not usable."
        }

        data class DimensionTooLarge(val width: Int, val height: Int) : Rejection {
            override fun message(): String =
                "Output size ${width}×${height} exceeds the supported maximum " +
                    "of $MAX_DIMENSION pixels per axis."
        }

        data class UnsupportedRotation(val degrees: Int) : Rejection {
            override fun message(): String =
                "Source rotation must be 0, 90, 180 or 270 degrees (requested $degrees)."
        }

        data class PanOutOfRange(val pan: Int, val tilt: Int) : Rejection {
            override fun message(): String =
                "Pan and tilt must be between -100 and 100 percent " +
                    "(requested pan $pan, tilt $tilt)."
        }
    }

    /** `Either`-style result without pulling in a dependency. */
    sealed interface Result {
        data class Success(val placement: Placement) : Result
        data class Failure(val rejection: Rejection) : Result
    }

    /**
     * Resolve one output placement.
     *
     * Total function: every input combination either yields a
     * mathematically consistent [Placement] or a named [Rejection].
     * There is no path where an unusable request produces a
     * plausible-looking rectangle.
     */
    fun resolve(
        sourceWidth: Int,
        sourceHeight: Int,
        outputWidth: Int,
        outputHeight: Int,
        scaling: ScalingMode,
        rotationDegrees: Int = 0,
        cropPanPercent: Int = 0,
        cropTiltPercent: Int = 0
    ): Result {
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            return Result.Failure(Rejection.InvalidSource(sourceWidth, sourceHeight))
        }
        if (outputWidth <= 0 || outputHeight <= 0) {
            return Result.Failure(Rejection.InvalidOutput(outputWidth, outputHeight))
        }
        if (outputWidth > MAX_DIMENSION || outputHeight > MAX_DIMENSION) {
            return Result.Failure(Rejection.DimensionTooLarge(outputWidth, outputHeight))
        }
        if (rotationDegrees !in SUPPORTED_ROTATIONS) {
            return Result.Failure(Rejection.UnsupportedRotation(rotationDegrees))
        }
        if (cropPanPercent !in -100..100 || cropTiltPercent !in -100..100) {
            return Result.Failure(Rejection.PanOutOfRange(cropPanPercent, cropTiltPercent))
        }

        // Rotation of the SOURCE content: a quarter turn swaps the
        // extents the fit maths sees. The output canvas is untouched.
        val quarterTurn = rotationDegrees == 90 || rotationDegrees == 270
        val srcW = if (quarterTurn) sourceHeight else sourceWidth
        val srcH = if (quarterTurn) sourceWidth else sourceHeight

        val outW = outputWidth.toDouble()
        val outH = outputHeight.toDouble()

        // Uniform scale only. FIT contains, FILL/CROP cover.
        val contain = minOf(outW / srcW, outH / srcH)
        val cover = maxOf(outW / srcW, outH / srcH)
        val scale = when (scaling) {
            ScalingMode.FIT -> contain
            ScalingMode.FILL, ScalingMode.CROP -> cover
        }

        // Painted size of the full (rotated) source at this scale.
        val paintedW = srcW * scale
        val paintedH = srcH * scale

        // What the canvas shows: FIT paints the whole source, FILL/CROP
        // paint exactly the canvas (so the source is cropped).
        val destW = if (scaling == ScalingMode.FIT) paintedW else outW
        val destH = if (scaling == ScalingMode.FIT) paintedH else outH

        // The crop is computed in SOURCE pixels, never in painted
        // pixels: `visible` is how much of the source the canvas can
        // show, and `overflow` how much is left over. Dividing here
        // (rather than at the end) is what makes pan/tilt land on real
        // source columns and keeps the crop independent of the scale.
        val visibleW = destW / scale
        val visibleH = destH / scale
        val overflowX = (srcW - visibleW).coerceAtLeast(0.0)
        val overflowY = (srcH - visibleH).coerceAtLeast(0.0)

        // Pan/tilt steer the visible window across the overflow. A
        // positive pan moves the view RIGHT (towards the frame's right
        // edge), a positive tilt moves it DOWN. The shift is scaled by
        // half the overflow, so ±100% always means "the edge of the
        // frame" — never "past the edge, showing blank".
        val panFraction = cropPanPercent.coerceIn(-100, 100) / 100.0
        val tiltFraction = cropTiltPercent.coerceIn(-100, 100) / 100.0
        val cropLeftSrc = (overflowX / 2.0 + (overflowX / 2.0) * panFraction)
            .coerceIn(0.0, overflowX)
        val cropTopSrc = (overflowY / 2.0 + (overflowY / 2.0) * tiltFraction)
            .coerceIn(0.0, overflowY)

        val sourceCrop = mapRotatedCropToSource(
            cropLeftSrc, cropTopSrc, visibleW, visibleH,
            sourceWidth, sourceHeight, rotationDegrees
        )

        // Destination: FIT is centred, FILL/CROP always cover the canvas.
        val destLeftD = if (scaling == ScalingMode.FIT) (outW - destW) / 2.0 else 0.0
        val destTopD = if (scaling == ScalingMode.FIT) (outH - destH) / 2.0 else 0.0

        val destination = Rect(
            left = edgeRound(destLeftD),
            top = edgeRound(destTopD),
            width = edgeRound(destLeftD + destW) - edgeRound(destLeftD),
            height = edgeRound(destTopD + destH) - edgeRound(destTopD)
        ).clampTo(outputWidth, outputHeight)

        val fill = fillBand(destination, outputWidth, outputHeight)

        return Result.Success(
            Placement(
                sourceCrop = sourceCrop,
                destination = destination,
                fill = fill,
                scale = scale,
                outputWidth = outputWidth,
                outputHeight = outputHeight,
                rotationDegrees = rotationDegrees,
                scaling = scaling
            )
        )
    }

    /**
     * Translate a crop expressed in ROTATED extents back to a rectangle
     * in the real captured frame.
     *
     * Rotation is about the frame centre, and the four cases are written
     * out explicitly rather than derived with a matrix, because these
     * four lines are the part most worth being able to read and check.
     */
    private fun mapRotatedCropToSource(
        leftRot: Double,
        topRot: Double,
        widthRot: Double,
        heightRot: Double,
        sourceWidth: Int,
        sourceHeight: Int,
        rotationDegrees: Int
    ): Rect {
        val w = sourceWidth.toDouble()
        val h = sourceHeight.toDouble()
        // Rotated-extent values → real-frame values.
        fun finish(l: Double, t: Double, ww: Double, hh: Double): Rect {
            val left = edgeRound(l).coerceIn(0, maxOf(0, sourceWidth - 1))
            val top = edgeRound(t).coerceIn(0, maxOf(0, sourceHeight - 1))
            val right = edgeRound(l + ww).coerceIn(left + 1, sourceWidth)
            val bottom = edgeRound(t + hh).coerceIn(top + 1, sourceHeight)
            return Rect(left, top, right - left, bottom - top)
        }
        return when (rotationDegrees) {
            90 -> finish(
                sourceWidth - (topRot + heightRot), leftRot,
                heightRot, widthRot
            )
            180 -> finish(
                w - (leftRot + widthRot), h - (topRot + heightRot),
                widthRot, heightRot
            )
            270 -> finish(
                topRot, sourceHeight - (leftRot + widthRot),
                heightRot, widthRot
            )
            else -> finish(leftRot, topRot, widthRot, heightRot)
        }
    }

    /**
     * Convert a top-left [destination] rectangle into the bottom-left
     * origin rectangle `glViewport` expects.
     *
     * All placement geometry is top-left pixels; OpenGL's viewport Y is
     * measured from the bottom edge of the framebuffer. Full-canvas and
     * symmetrically centred placements happen to be invariant under this
     * conversion, which hid the missing conversion for odd letterbox
     * totals (a one-pixel vertical shift) and would invert any
     * intentionally asymmetric placement.
     */
    fun bottomLeftViewport(outputWidth: Int, outputHeight: Int, destination: Rect): Rect {
        require(outputWidth > 0 && outputHeight > 0) { "canvas must be positive" }
        require(destination.left >= 0 && destination.top >= 0 &&
            destination.width >= 0 && destination.height >= 0 &&
            destination.left + destination.width <= outputWidth &&
            destination.top + destination.height <= outputHeight) {
            "destination $destination is outside ${outputWidth}x$outputHeight canvas"
        }
        return Rect(
            left = destination.left,
            top = outputHeight - destination.top - destination.height,
            width = destination.width,
            height = destination.height
        )
    }

    /**
     * The uncovered band of the canvas, or [Rect.ZERO] when covered.
     *
     * FIT centres the source, so when the aspect ratios differ there
     * are TWO equal bands (left+right, or top+bottom). A single [Rect]
     * cannot express two disjoint regions, so this reports ONE band —
     * the left band or the top band — whose `width`/`height` is the
     * per-side inset. [Placement.letterboxed] is the "are there bars at
     * all" question; this rect answers "how big is each one".
     *
     * Only FIT can leave bars: FILL and CROP always cover.
     */
    private fun fillBand(destination: Rect, outputWidth: Int, outputHeight: Int): Rect {
        if (destination.isEmpty) return Rect(0, 0, outputWidth, outputHeight)
        return when {
            destination.height < outputHeight -> Rect(0, 0, outputWidth, destination.top)
            destination.width < outputWidth -> Rect(0, 0, destination.left, outputHeight)
            else -> Rect.ZERO
        }
    }

    /**
     * Round half-up to an integer edge.
     *
     * Kept as one function so that both the origin and the far edge of a
     * rectangle go through identical arithmetic; computing `width` as
     * `round(x + w) - round(x)` is what keeps neighbouring geometry
     * seam-free. Rounding is half-UP (ties towards +infinity), which is
     * what the pixel expectations in the tests are derived from.
     */
    private fun edgeRound(value: Double): Int =
        // Half-up, explicitly. `kotlin.math.round` is Math.rint, which
        // rounds ties to EVEN: round(1312.5) = 1312, not 1313. That
        // silently shifted a right-edge pan one pixel off the documented
        // contract (and off the frame edge the docs promise). floor(x+0.5)
        // is the documented "round half-up" for the non-negative values
        // this file produces.
        kotlin.math.floor(value + 0.5).toInt()

    private fun Rect.clampTo(maxW: Int, maxH: Int): Rect {
        val left = left.coerceIn(0, maxW)
        val top = top.coerceIn(0, maxH)
        return Rect(
            left = left,
            top = top,
            width = width.coerceIn(0, maxW - left),
            height = height.coerceIn(0, maxH - top)
        )
    }

    // ---- convenience for callers -------------------------------------

    /**
     * Resolve using a destination profile's own canvas and scaling
     * settings. Kept here (rather than in the profile) so the profile
     * stays a plain data model and this file stays the only place that
     * knows the geometry rules.
     */
    fun resolveFor(
        sourceWidth: Int,
        sourceHeight: Int,
        profile: com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile,
        rotationDegrees: Int = 0
    ): Result {
        val (outW, outH) = profile.dimensions()
        return resolve(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            outputWidth = outW,
            outputHeight = outH,
            scaling = profile.scaling,
            rotationDegrees = rotationDegrees,
            cropPanPercent = profile.cropPanPercent,
            cropTiltPercent = profile.cropTiltPercent
        )
    }
}
