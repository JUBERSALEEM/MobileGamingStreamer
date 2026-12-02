package com.arcstream.studio.ui.model

import kotlin.math.abs

/**
 * The scene engine's geometry core.
 *
 * ## Why this file exists
 *
 * Every defect found in the audit came from the same class of mistake: **a rectangle being derived from
 * the wrong pair of numbers.** A resize multiplied where it should have divided; a fit clamped one bound
 * instead of two; a band shrank to its picture and then a capture re-scaled it. Those formulas were spread
 * across the canvas composable and the store, each with its own copy of the aspect maths, so a fix in one
 * place could not be trusted in the other.
 *
 * This module is the single authority. It is pure Kotlin — no Compose, no Android — which is what makes it
 * testable, and it separates the three concepts every compositor must keep apart:
 *
 *  - **canvas** — the output frame (1080×1920), a coordinate system in fractions 0..1;
 *  - **content** — what the source actually contains (2400×1080), independent of where it is drawn;
 *  - **transform** — a rectangle in canvas space (x, y, w, h) plus rotation.
 *
 * A portrait canvas may hold a landscape source, a square image and a portrait camera at once. Nothing in
 * here lets one of those dimensions leak into another: [Quad] is always canvas space, and the content's
 * aspect only ever enters through an explicit parameter that says which formula is being applied.
 */
data class Quad(val x: Float, val y: Float, val w: Float, val h: Float) {

    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val centreX: Float get() = x + w / 2f
    val centreY: Float get() = y + h / 2f

    /** True when every member is a real, positive-size rectangle. NaN fails every comparison, so it fails here. */
    val isSane: Boolean
        get() = x.isFinite() && y.isFinite() && w.isFinite() && h.isFinite() && w >= SceneGeometry.MIN_SIZE && h >= SceneGeometry.MIN_SIZE

    /** Keeps the rectangle's size and pins it inside the frame. Position only — size is never rewritten. */
    fun clampedToFrame(): Quad = copy(
        x = x.coerceIn(0f, (1f - w).coerceAtLeast(0f)),
        y = y.coerceIn(0f, (1f - h).coerceAtLeast(0f))
    )
}

/**
 * The engine's geometric constants and formulas.
 *
 * Every function here is total: given any finite input it returns a sane rectangle, and given a
 * non-finite one (a NaN from a broken gesture or a corrupt file) it returns [Quad.isSane] false rather than
 * propagating the NaN into the scene. Nothing in the app should compute a source rectangle any other way.
 */
object SceneGeometry {

    /** Below this a source cannot be grabbed again. Matches the canvas's own minimum grab size. */
    const val MIN_SIZE = 0.06f

    /** At least this much of a dragged off-canvas source stays reachable for recovery. */
    const val MIN_GRAB_VISIBILITY = 0.08f

    /** How close to an edge counts as aimed at it, as a fraction of the frame. */
    const val SNAP = 0.02f

    // ------------------------------------------------------------------ canvas <-> content

    /**
     * Height, in canvas fractions, of a rectangle this wide whose **content** has [contentAspect].
     *
     * The one formula the whole engine turns on. In canvas fractions a rectangle's on-screen shape is
     * `(w × canvasWidth) / (h × canvasHeight)`, so holding the content's shape means
     * `h = w · canvasAspect / contentAspect`. Dividing instead of multiplying is what an inverted version
     * of this got wrong: for a 20:9 source on a 9:16 canvas it asks for a box twice as tall as the frame
     * and the clamp hides the error until the result is "the whole canvas".
     */
    fun heightForWidth(w: Float, contentAspect: Float, canvasAspect: Float): Float {
        if (!w.isFinite() || !contentAspect.isFinite() || !canvasAspect.isFinite() ||
            contentAspect <= 0f || canvasAspect <= 0f || w <= 0f
        ) return MIN_SIZE
        return (w * canvasAspect / contentAspect).takeIf { it.isFinite() }?.coerceIn(MIN_SIZE, 1f) ?: MIN_SIZE
    }

    /** Width, in canvas fractions, of a rectangle this tall whose content has [contentAspect]. */
    fun widthForHeight(h: Float, contentAspect: Float, canvasAspect: Float): Float {
        if (!h.isFinite() || !contentAspect.isFinite() || !canvasAspect.isFinite() ||
            contentAspect <= 0f || canvasAspect <= 0f || h <= 0f
        ) return MIN_SIZE
        return (h * contentAspect / canvasAspect).takeIf { it.isFinite() }?.coerceIn(MIN_SIZE, 1f) ?: MIN_SIZE
    }

    /**
     * The largest box of this content shape that fits **inside** the frame, centred.
     *
     * Bounded on both axes. A one-sided version (width = 1, height derived, clamped) turns any source
     * taller than the frame into a full-frame plate — a portrait display on a portrait canvas being the
     * case that made it obvious.
     */
    fun fitInside(aspect: Float, canvas: SceneAspect): Quad =
        fitInside(aspect, canvas.width.toFloat() / canvas.height.toFloat())

    fun fitInside(contentAspect: Float, canvasAspect: Float): Quad {
        val a = if (contentAspect > 0f) contentAspect else canvasAspect
        val hFromWidth = canvasAspect / a
        return if (hFromWidth <= 1f) {
            val h = hFromWidth.coerceIn(MIN_SIZE, 1f)
            Quad(0f, (1f - h) / 2f, 1f, h)
        } else {
            val w = (a / canvasAspect).coerceIn(MIN_SIZE, 1f)
            Quad((1f - w) / 2f, 0f, w, 1f)
        }
    }

    /**
     * The box that **covers** the frame: the frame itself.
     *
     * Covering is a statement about how the picture fills its box, not about the box being larger than the frame.
     * The earlier version made the box overflow — a portrait capture on a landscape canvas became a box 2.36 frames
     * tall, and a landscape one on a landscape canvas a box half the frame wide — which `FILL` then cropped again,
     * on top of the crop the box already implied. The visible results were the two the screenshots show: a picture
     * blown up far past what was asked for, and a thin half-width strip with the background showing beside it.
     *
     * With the box equal to the frame, `FILL` crops exactly the overflow and nothing else, `FIT` would letterbox
     * (hence callers pairing this with `FILL`), and the broadcaster can still shrink, stretch or move the box by
     * hand afterwards — which is the independent adjustability the brief asks for.
     *
     * The canvas is the only argument because the answer never depended on the content.
     */
    fun coverFrame(canvas: SceneAspect): Quad = Quad(0f, 0f, 1f, 1f)

    /**
     * The frame's full width, height from the content's shape.
     *
     * This is the operation in the brief's worked example: a 2400×1080 (20:9) capture on a 1080×1920
     * canvas is 1080 wide and 486 tall — `1920 · (1080/1920) · (1920/1080) · …` reduces to
     * `h = w · canvasAspect / contentAspect = 1 · 0.5625 / 2.222 = 0.253`, i.e. 486 of 1920 px.
     */
    fun fullWidth(aspect: Float, canvas: SceneAspect, anchorY: Float? = null): Quad {
        val canvasAspect = canvas.width.toFloat() / canvas.height.toFloat()
        val h = heightForWidth(1f, aspect, canvasAspect)
        val y = anchorY?.coerceIn(0f, 1f - h) ?: ((1f - h) / 2f)
        return Quad(0f, y, 1f, h)
    }

    // ------------------------------------------------------------------ placement

    /**
     * A band — one third of the frame — as a bounding box sized to how the picture will be presented.
     *
     * [LayerFit.FIT] makes the band the **picture's shape**, as large as the third allows and centred in
     * it, so the whole picture is visible and fills its window. [LayerFit.FILL] and [LayerFit.STRETCH] keep
     * the full-width third, because that is what covering the third means. In every case the rectangle
     * stays inside its third, so a source in a band never eats its neighbours.
     */
    fun band(aspect: Float, canvas: SceneAspect, zone: SceneZone, fit: LayerFit): Quad {
        val canvasAspect = canvas.width.toFloat() / canvas.height.toFloat()
        val bandY = when (zone) {
            SceneZone.TOP -> 0f
            SceneZone.CENTRE -> 1f / 3f
            SceneZone.BOTTOM -> 2f / 3f
        }
        val bandH = 1f / 3f
        if (fit != LayerFit.FIT) return Quad(0f, bandY, 1f, bandH)

        val a = if (aspect > 0f) aspect else canvasAspect
        val hFromWidth = canvasAspect / a
        return if (hFromWidth <= bandH) {
            val h = hFromWidth.coerceIn(MIN_SIZE, bandH)
            Quad(0f, bandY + (bandH - h) / 2f, 1f, h)
        } else {
            // The third is shorter than the picture's shape at full width, so the band narrows and uses the third's
            // full height: the largest window of the picture's own shape a third can hold. It can look small — a
            // 1.125 picture in a third of a landscape frame is 0.211 of its width — but that is what fitting a
            // picture into a third means, and the answer to it is a bigger box (full bleed, the default) rather
            // than a box that no longer has the picture's shape.
            val w = (bandH * a / canvasAspect).coerceIn(MIN_SIZE, 1f)
            Quad((1f - w) / 2f, bandY, w, bandH)
        }
    }

    /** Whether a rectangle occupies exactly a band: full width, one third tall, starting on a boundary. */
    fun isBand(quad: Quad): Boolean {
        val onBoundary = listOf(0f, 1f / 3f, 2f / 3f).any { abs(it - quad.y) < SNAP }
        return quad.w >= 0.999f && onBoundary && abs(quad.h - 1f / 3f) < SNAP
    }

    // ------------------------------------------------------------------ interaction

    /**
     * Where a source sits after a drag, in canvas fractions.
     *
     * Movement is a **position** operation and nothing else: the size is never recomputed, so a drag can
     * never change a picture's scale. The result may extend past the frame, which the compositor clips; only
     * a small visible grab strip is retained so an off-canvas source can be recovered. Fully fitting every box
     * inside the frame both defeats intentional overscan and creates an empty range when a source exceeds it.
     */
    fun moved(from: Quad, dx: Float, dy: Float, allowOffCanvas: Boolean = true): Quad {
        if (!from.isSane || !dx.isFinite() || !dy.isFinite()) return from
        val rawX = from.x + dx
        val rawY = from.y + dy
        if (!rawX.isFinite() || !rawY.isFinite()) return from
        val nx = snapEdge(rawX, from)
        val ny = snapEdge(rawY, from)
        if (!allowOffCanvas) return from.copy(x = nx, y = ny).clampedToFrame()

        // Permit intentional overscan, but never let a drag strand the whole source beyond an edge. Keeping at
        // least a small grab strip visible makes off-canvas framing reversible and avoids empty coerceIn ranges
        // for sources wider/taller than the canvas (the crash reported from RectF.offset).
        val visibleX = minOf(from.w, MIN_GRAB_VISIBILITY)
        val visibleY = minOf(from.h, MIN_GRAB_VISIBILITY)
        val minX = -from.w + visibleX
        val maxX = 1f - visibleX
        val minY = -from.h + visibleY
        val maxY = 1f - visibleY
        return from.copy(
            x = nx.coerceIn(minX, maxX),
            y = ny.coerceIn(minY, maxY)
        )
    }

    private fun snapEdge(value: Float, _quad: Quad): Float {
        // Snap to the frame's own edges when the drag lands within SNAP of them. Only the frame edges: a
        // source snapped to its *own* former edge would stick to the finger.
        val candidates = floatArrayOf(0f, 1f)
        for (edge in candidates) {
            if (abs(value - edge) <= SNAP) return edge
        }
        return value
    }

    /**
     * The rectangle after dragging one grip.
     *
     * [proportional] is what a **corner** means: the picture keeps its content's shape. Edges change one
     * dimension, which is a free resize and is allowed to change the shape — that is the difference between
     * a handle and a corner in every compositor, and it is the only way to intentionally stretch a box.
     *
     * The proportional branch derives the height from the **width** through [heightForWidth] and moves the
     * opposite edge, so the anchor is the corner being dragged from — never the centre, never the origin.
     */
    fun resized(
        from: Quad,
        movesLeft: Boolean,
        movesRight: Boolean,
        movesTop: Boolean,
        movesBottom: Boolean,
        dx: Float,
        dy: Float,
        contentAspect: Float,
        canvasAspect: Float,
        proportional: Boolean
    ): Quad {
        if (!from.isSane || !dx.isFinite() || !dy.isFinite()) return from
        var left = from.x
        var top = from.y
        var right = from.right
        var bottom = from.bottom

        if (movesLeft) left = (left + dx).coerceAtMost(right - MIN_SIZE)
        if (movesRight) right = (right + dx).coerceAtLeast(left + MIN_SIZE)
        if (movesTop) top = (top + dy).coerceAtMost(bottom - MIN_SIZE)
        if (movesBottom) bottom = (bottom + dy).coerceAtLeast(top + MIN_SIZE)

        val corner = (movesLeft || movesRight) && (movesTop || movesBottom)
        if (corner && proportional) {
            val targetH = heightForWidth(right - left, contentAspect, canvasAspect)
            if (movesBottom) {
                bottom = top + targetH
            } else {
                top = bottom - targetH
            }
            // The derived height can push the box past the frame edge; pull it back by **height**, which is
            // the dimension the ratio owns, so the width stays as dragged and the shape stays correct.
            if (bottom > 1f) {
                bottom = 1f
                top = (bottom - targetH).coerceAtLeast(0f)
            }
            if (top < 0f) {
                top = 0f
                bottom = (top + targetH).coerceAtMost(1f)
            }
        }

        val safeWidth = (right - left).coerceAtLeast(MIN_SIZE)
        val safeHeight = (bottom - top).coerceAtLeast(MIN_SIZE)
        // Subtracting two Float edges can round a nominal minimum (for example 0.16 - 0.10) just below MIN_SIZE.
        // Store the constrained span directly, keeping the stationary edge as the resize anchor.
        val safeLeft = if (movesLeft && !movesRight) right - safeWidth else left
        val safeTop = if (movesTop && !movesBottom) bottom - safeHeight else top
        return Quad(safeLeft, safeTop, safeWidth, safeHeight)
    }

    /** Rotation, normalised to [0, 360). A rotation never touches position, size or anchor. */
    fun rotation(current: Float, delta: Float): Float {
        if (!current.isFinite() || !delta.isFinite()) return 0f
        val next = (current + delta) % 360f
        return if (next < 0f) next + 360f else next
    }

    /**
     * Whether a stored rectangle can be trusted.
     *
     * Used on every read from disk and every write from a gesture. A NaN survives serialisation as the
     * string "NaN" and comes back as a rectangle that draws nothing and cannot be selected — a source the
     * user cannot see or remove. Rejecting it at the boundary is the only place it can be fixed.
     */
    fun isTrustworthy(quad: Quad): Boolean = quad.isSane
}

/**
 * How a picture's content sits inside its transform rectangle.
 *
 * Converted to the rasteriser's content scale by the canvas; kept here so the geometry module and the
 * store speak about presentation without importing anything from Compose.
 */
internal enum class FitMode { FIT, FILL, STRETCH }
