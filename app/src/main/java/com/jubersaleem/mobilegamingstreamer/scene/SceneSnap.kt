package com.jubersaleem.mobilegamingstreamer.scene

import kotlin.math.roundToInt

/**
 * R5 canvas interaction core: drag snapping with alignment guides,
 * safe bounds, and FIT/FILL/FULL frame actions. Pure Kotlin: no
 * Android, threads, or I/O.
 *
 * Snapping is per-axis, deterministic, and total: given the dragged
 * frame's gesture-start anchor, the unsnapped finger delta, peer
 * frames, and the canvas, [SceneSnapPolicy.snapMove] returns the
 * snapped delta plus the guide lines to render. With snapping off
 * (or nothing in range) the result is the unsnapped proposal
 * bit-for-bit — snapping can never drift a drag.
 */

/** Snap grid pitch in canvas pixels. */
internal const val SNAP_GRID_STEP_PX = 20

/** Attraction radius in canvas pixels (strict `<`: ties at exactly the threshold do not snap). */
internal const val SNAP_THRESHOLD_PX = 12f

/** Safe bounds: a drag always keeps this much frame visible per axis (canvas pixels). */
internal const val SNAP_VISIBLE_MARGIN_PX = 48f

/** Alignment guides in canvas pixels: vertical lines (x) + horizontal lines (y). */
internal data class SceneSnapGuides(
    val verticalX: List<Float>,
    val horizontalY: List<Float>
) {
    companion object {
        val EMPTY = SceneSnapGuides(emptyList(), emptyList())
    }
}

/** Snapped move-delta (canvas pixels, gesture-start relative) + guides. */
internal data class SceneSnapResult(
    val dxPx: Float,
    val dyPx: Float,
    val guides: SceneSnapGuides
)

internal object SceneSnapPolicy {
    /**
     * Axis-aligned bounding box of a canvas-space quad (rounded to
     * integer pixels). Null for wrong-sized, non-finite, or
     * degenerate (zero-area) quads — never throws.
     */
    fun aabbFromQuad(quadPx: FloatArray): SceneRectPx? {
        if (quadPx.size != 8 || !quadPx.all { it.isFinite() }) return null
        val minX = minOf(quadPx[0], quadPx[2], quadPx[4], quadPx[6]).roundToInt()
        val minY = minOf(quadPx[1], quadPx[3], quadPx[5], quadPx[7]).roundToInt()
        val maxX = maxOf(quadPx[0], quadPx[2], quadPx[4], quadPx[6]).roundToInt()
        val maxY = maxOf(quadPx[1], quadPx[3], quadPx[5], quadPx[7]).roundToInt()
        val rect = SceneRectPx(minX, minY, maxX, maxY)
        return if (rect.isValid) rect else null
    }

    /**
     * Clamps a frame center so at least [SNAP_VISIBLE_MARGIN_PX] of
     * the frame stays over the canvas per axis (frames narrower than
     * twice the margin clamp fully inside). Invalid canvas returns
     * the input untouched; non-finite centers fall back to the
     * canvas center (defensive — gesture math cannot produce NaN).
     * The `+0f` normalizes -0.0 to 0.0 for clean compare/encode.
     */
    fun clampCenterToSafeBounds(
        cx: Float,
        cy: Float,
        frameW: Float,
        frameH: Float,
        canvasW: Int,
        canvasH: Int
    ): Pair<Float, Float> {
        if (canvasW <= 0 || canvasH <= 0) return Pair(cx, cy)
        val w = if (frameW.isFinite() && frameW > 0f) frameW else 0f
        val h = if (frameH.isFinite() && frameH > 0f) frameH else 0f
        val allowX = (w / 2f - SNAP_VISIBLE_MARGIN_PX).coerceAtLeast(0f)
        val allowY = (h / 2f - SNAP_VISIBLE_MARGIN_PX).coerceAtLeast(0f)
        val sx = if (cx.isFinite()) cx else canvasW.toFloat() / 2f
        val sy = if (cy.isFinite()) cy else canvasH.toFloat() / 2f
        return Pair(
            sx.coerceIn(-allowX, canvasW.toFloat() + allowX) + 0f,
            sy.coerceIn(-allowY, canvasH.toFloat() + allowY) + 0f
        )
    }

    /**
     * Snaps an in-progress move drag. [startAabb] is the dragged
     * frame at gesture start (canvas pixels); ([deltaX], [deltaY])
     * the unsnapped finger travel. The proposal is safe-clamped,
     * then each axis snaps independently: frame attractors (min,
     * center, max — in that order) against candidates (grid lines
     * ascending, canvas min/center/max, then each peer's
     * min/center/max in list order). Nearest wins; ties keep the
     * FIRST pair in iteration order; attraction is strict
     * (`< [SNAP_THRESHOLD_PX]`). Guides carry the winning candidate
     * lines (deduplicated). With [snapEnabled] false the clamped
     * proposal passes through untouched with empty guides.
     */
    fun snapMove(
        startAabb: SceneRectPx,
        deltaX: Float,
        deltaY: Float,
        peerAabbs: List<SceneRectPx>,
        canvasW: Int,
        canvasH: Int,
        snapEnabled: Boolean
    ): SceneSnapResult {
        val frameW = (startAabb.right - startAabb.left).toFloat()
        val frameH = (startAabb.bottom - startAabb.top).toFloat()
        val startCx = (startAabb.left + startAabb.right).toFloat() / 2f
        val startCy = (startAabb.top + startAabb.bottom).toFloat() / 2f
        val safeDx = if (deltaX.isFinite()) deltaX else 0f
        val safeDy = if (deltaY.isFinite()) deltaY else 0f
        val (clampedCx, clampedCy) = clampCenterToSafeBounds(
            startCx + safeDx, startCy + safeDy, frameW, frameH, canvasW, canvasH
        )
        if (!snapEnabled) {
            return SceneSnapResult(clampedCx - startCx, clampedCy - startCy, SceneSnapGuides.EMPTY)
        }
        val halfW = frameW / 2f
        val halfH = frameH / 2f
        val attractX = floatArrayOf(clampedCx - halfW, clampedCx, clampedCx + halfW)
        val attractY = floatArrayOf(clampedCy - halfH, clampedCy, clampedCy + halfH)
        val candX = candidates(canvasW, peerAabbs.map {
            floatArrayOf(it.left.toFloat(), (it.left + it.right).toFloat() / 2f, it.right.toFloat())
        })
        val candY = candidates(canvasH, peerAabbs.map {
            floatArrayOf(it.top.toFloat(), (it.top + it.bottom).toFloat() / 2f, it.bottom.toFloat())
        })
        val (snapDx, guideX) = snapAxis(attractX, candX)
        val (snapDy, guideY) = snapAxis(attractY, candY)
        return SceneSnapResult(
            clampedCx - startCx + snapDx,
            clampedCy - startCy + snapDy,
            SceneSnapGuides(
                if (guideX == null) emptyList() else listOf(guideX),
                if (guideY == null) emptyList() else listOf(guideY)
            )
        )
    }

    private fun candidates(canvasDim: Int, peerTriples: List<FloatArray>): FloatArray {
        val out = mutableListOf<Float>()
        if (canvasDim > 0) {
            var g = 0
            while (g <= canvasDim) {
                out.add(g.toFloat())
                g += SNAP_GRID_STEP_PX
            }
            out.add(0f)
            out.add(canvasDim.toFloat() / 2f)
            out.add(canvasDim.toFloat())
        }
        for (triple in peerTriples) {
            if (triple.all { it.isFinite() }) {
                out.add(triple[0])
                out.add(triple[1])
                out.add(triple[2])
            }
        }
        return out.toFloatArray()
    }

    /**
     * Returns the snap shift plus the winning candidate line (null
     * when nothing attracts). First pair in iteration order wins
     * ties (strict `<` keeps the incumbent).
     */
    private fun snapAxis(attractors: FloatArray, candidates: FloatArray): Pair<Float, Float?> {
        var bestDist = SNAP_THRESHOLD_PX
        var bestShift = 0f
        var bestLine: Float? = null
        for (attractor in attractors) {
            if (!attractor.isFinite()) continue
            for (candidate in candidates) {
                val dist = kotlin.math.abs(attractor - candidate)
                if (dist < bestDist) {
                    bestDist = dist
                    bestShift = candidate - attractor
                    bestLine = candidate
                }
            }
        }
        return Pair(bestShift, bestLine)
    }
}

/**
 * R5 frame actions: FIT / FILL / FULL CANVAS / RESET as absolute
 * transforms through [SceneInspector]'s center/scale math. The home is
 * the anchor rect at 100% ([rect] w/h); ratio math is float-exact and
 * the shared [SceneLayerTransform.clamped] bounds the result.
 */
internal object SceneCanvasFrame {
    /**
     * Contains the home inside the canvas, centered, aspect-preserved.
     * Degenerate rect/canvas returns [current] clamped (no-op, pinned).
     */
    fun transformForFit(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        canvasW: Int,
        canvasH: Int
    ): SceneLayerTransform {
        val ratio = coverRatio(rect, canvasW, canvasH, cover = false) ?: return current.clamped()
        return frameTransform(rect, current, canvasW, canvasH, ratio, resetRotation = false)
    }

    /**
     * Covers the canvas (center-cropped by the canvas edge),
     * centered, aspect-preserved.
     */
    fun transformForFill(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        canvasW: Int,
        canvasH: Int
    ): SceneLayerTransform {
        val ratio = coverRatio(rect, canvasW, canvasH, cover = true) ?: return current.clamped()
        return frameTransform(rect, current, canvasW, canvasH, ratio, resetRotation = false)
    }

    /**
     * Full-canvas upright cover: FILL scale + centering + rotation
     * reset, so the layer truly fills the frame axis-aligned.
     */
    fun transformForFullCanvas(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        canvasW: Int,
        canvasH: Int
    ): SceneLayerTransform {
        val ratio = coverRatio(rect, canvasW, canvasH, cover = true) ?: return current.clamped()
        return frameTransform(rect, current, canvasW, canvasH, ratio, resetRotation = true)
    }

    /** RESET: the identity home (anchor placement, 100%, unrotated). */
    fun transformForReset(): SceneLayerTransform = SceneLayerTransform.IDENTITY

    private fun coverRatio(rect: SceneRectPx, canvasW: Int, canvasH: Int, cover: Boolean): Float? {
        val baseW = (rect.right - rect.left).toFloat()
        val baseH = (rect.bottom - rect.top).toFloat()
        if (baseW <= 0f || baseH <= 0f || canvasW <= 0 || canvasH <= 0) return null
        val rx = canvasW.toFloat() / baseW
        val ry = canvasH.toFloat() / baseH
        if (!rx.isFinite() || !ry.isFinite() || rx <= 0f || ry <= 0f) return null
        return if (cover) maxOf(rx, ry) else minOf(rx, ry)
    }

    private fun frameTransform(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        canvasW: Int,
        canvasH: Int,
        ratio: Float,
        resetRotation: Boolean
    ): SceneLayerTransform {
        // Scale about the anchor center preserves the home center;
        // then move the center onto the canvas center (exact: center
        // = anchor center + offset under any rotation).
        val scaled = current.copy(scalePct = (ratio * 100f).roundToInt())
        val centered = SceneInspector.transformForCenter(
            rect, scaled, canvasW.toFloat() / 2f, canvasH.toFloat() / 2f
        )
        return if (resetRotation) centered.copy(rotDeg = 0) else centered
    }
}
