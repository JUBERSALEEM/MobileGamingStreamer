package com.jubersaleem.mobilegamingstreamer.scene

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * K3 free-transform model: pure placement geometry shared by the GL
 * renderer and the editor preview. Pure Kotlin: no Android, threads,
 * or I/O.
 *
 * A [SceneLayerTransform] is a layer's HOME on the canvas: integer
 * pixel offset, integer percent scale, integer degree rotation
 * (positive = visually clockwise, matching [SceneAnimTransform] and
 * `Canvas.rotate`). Scale/rotation pivot about the anchor-rect center;
 * translation applies after (same shape as J3's `putCorner`, so the
 * identity transform reproduces every legacy output bit-for-bit).
 *
 * Composition order is STATIC INNER, ANIMATION OUTER: the static
 * transform places the layer, then any animation plays about the
 * placed (home) center. Animation pivots on the placed-quad center,
 * which equals the anchor-rect center exactly when static is identity
 * — so all J3 behavior is preserved verbatim for untransformed layers.
 *
 * Corner order everywhere is BL, BR, TL, TR (8 floats, Y-down pixel
 * space), matching the triangle-strip vertex order of
 * [SceneTextLayerLayout.ndcQuad]. The GL path consumes NDC quads, the
 * preview consumes normalized quads plus [SceneDrawFrame]s derived
 * from the SAME quad by [SceneTransformResolve.drawFrameFromQuad] —
 * no renderer recalculates geometry independently (parity pinned).
 */

/** Scale bounds: 1% (degenerate-safe) to 400% (upscale blur, no crash). */
internal const val MIN_LAYER_SCALE_PCT = 1
internal const val MAX_LAYER_SCALE_PCT = 400

/** Offset bounds: a layer can leave the canvas, but not absurdly far. */
internal const val MAX_LAYER_OFFSET_PX = 16384

/** Editor viewport zoom bounds (pure view state, never persisted). */
internal const val MIN_EDITOR_ZOOM = 0.5f
internal const val MAX_EDITOR_ZOOM = 4f

/**
 * One layer's free-transform home. Public: a [StreamSceneLayer] field,
 * crossing editor composable boundaries like [SceneLayerAnimation].
 * Validity is render-gated, never fatal: [sanitized] degrades any
 * out-of-range value to [IDENTITY], so a corrupt transform can never
 * drop a layer (codec and spec both sanitize; the layer always
 * renders at its anchor home instead).
 */
data class SceneLayerTransform(
    val dxPx: Int = 0,
    val dyPx: Int = 0,
    val scalePct: Int = 100,
    val rotDeg: Int = 0
) {
    fun isIdentity(): Boolean =
        dxPx == 0 && dyPx == 0 && scalePct == 100 && normalizedRot() == 0

    /** Rotation normalized to 0..359 (any stored int is harmless). */
    fun normalizedRot(): Int = ((rotDeg % 360) + 360) % 360

    /** Null unless offsets/scales are in range (rotation always legal). */
    fun validated(): SceneLayerTransform? {
        if (dxPx < -MAX_LAYER_OFFSET_PX || dxPx > MAX_LAYER_OFFSET_PX) return null
        if (dyPx < -MAX_LAYER_OFFSET_PX || dyPx > MAX_LAYER_OFFSET_PX) return null
        if (scalePct < MIN_LAYER_SCALE_PCT || scalePct > MAX_LAYER_SCALE_PCT) return null
        return SceneLayerTransform(dxPx, dyPx, scalePct, normalizedRot())
    }

    /** [validated] with identity fallback — never null, never throws. */
    fun sanitized(): SceneLayerTransform = validated() ?: IDENTITY

    /**
     * Per-field clamp (gestures/inspector): out-of-range values stop
     * at the boundary instead of resetting the whole transform.
     */
    fun clamped(): SceneLayerTransform = SceneLayerTransform(
        dxPx.coerceIn(-MAX_LAYER_OFFSET_PX, MAX_LAYER_OFFSET_PX),
        dyPx.coerceIn(-MAX_LAYER_OFFSET_PX, MAX_LAYER_OFFSET_PX),
        scalePct.coerceIn(MIN_LAYER_SCALE_PCT, MAX_LAYER_SCALE_PCT),
        normalizedRot()
    )

    fun encode(): String = "$dxPx,$dyPx,$scalePct,${normalizedRot()}"

    companion object {
        val IDENTITY = SceneLayerTransform()

        fun of(dxPx: Int, dyPx: Int, scalePct: Int, rotDeg: Int): SceneLayerTransform? =
            SceneLayerTransform(dxPx, dyPx, scalePct, rotDeg).validated()

        /**
         * Strict parse of [encode]'s `"dx,dy,pct,rot"` shape. Null on
         * any garbage or out-of-range value (callers degrade to
         * identity — the codec never drops the layer).
         */
        fun parse(token: String): SceneLayerTransform? {
            val parts = token.split(",")
            if (parts.size != 4) return null
            val dx = parts[0].toIntOrNull() ?: return null
            val dy = parts[1].toIntOrNull() ?: return null
            val pct = parts[2].toIntOrNull() ?: return null
            val rot = parts[3].toIntOrNull() ?: return null
            return of(dx, dy, pct, rot)
        }
    }
}

/**
 * Canvas draw frame derived FROM a resolved quad (never computed
 * independently): center + half extents + rotation for
 * rotate-around-pivot drawing. Canvas-pixel space, scale-free degrees.
 */
internal data class SceneDrawFrame(
    val cx: Float,
    val cy: Float,
    val halfW: Float,
    val halfH: Float,
    val rotDeg: Float
)

/** One pickable quad in canvas-pixel space (draw order = list order). */
internal data class ScenePickQuad(
    val id: String,
    val quadPx: FloatArray
)

/**
 * Editor-only canvas viewport: zoom + the canvas pixel under the
 * screen center. Pure math; state lives in editor `remember` only —
 * it is never persisted, never encoded, and never referenced by GL
 * or service code (structural pin in SceneTransformTest).
 */
internal data class SceneEditorViewport(
    val zoom: Float = 1f,
    val centerX: Float = 0f,
    val centerY: Float = 0f
) {
    fun clampedZoom(): SceneEditorViewport =
        copy(zoom = zoom.coerceIn(MIN_EDITOR_ZOOM, MAX_EDITOR_ZOOM))

    fun toScreenX(x: Float, screenW: Float, canvasW: Float): Float {
        val base = screenW / canvasW
        return screenW / 2f + (x - centerX) * base * zoom
    }

    fun toScreenY(y: Float, screenH: Float, canvasH: Float): Float {
        val base = screenH / canvasH
        return screenH / 2f + (y - centerY) * base * zoom
    }

    fun toCanvasX(sx: Float, screenW: Float, canvasW: Float): Float {
        val base = screenW / canvasW
        return centerX + (sx - screenW / 2f) / (base * zoom)
    }

    fun toCanvasY(sy: Float, screenH: Float, canvasH: Float): Float {
        val base = screenH / canvasH
        return centerY + (sy - screenH / 2f) / (base * zoom)
    }

    /**
     * Zooms by [factor] about a screen focus point (pinch anchor):
     * the canvas pixel under the focus stays under the focus.
     */
    fun zoomAt(
        focusSx: Float,
        focusSy: Float,
        factor: Float,
        screenW: Float,
        screenH: Float,
        canvasW: Float,
        canvasH: Float
    ): SceneEditorViewport {
        val base = zoom.coerceIn(MIN_EDITOR_ZOOM, MAX_EDITOR_ZOOM)
        val fx = copy(zoom = base).toCanvasX(focusSx, screenW, canvasW)
        val fy = copy(zoom = base).toCanvasY(focusSy, screenH, canvasH)
        val next = (base * factor).coerceIn(MIN_EDITOR_ZOOM, MAX_EDITOR_ZOOM)
        val applied = next / base
        return SceneEditorViewport(next, fx - (fx - centerX) / applied, fy - (fy - centerY) / applied)
    }

    companion object {
        /** Identity view: reproduces the legacy direct mapping exactly. */
        fun default(canvasW: Int, canvasH: Int): SceneEditorViewport =
            SceneEditorViewport(1f, canvasW.toFloat() / 2f, canvasH.toFloat() / 2f)
    }
}

/** Single pure composition core for GL + preview + hit-test. */
internal object SceneTransformResolve {
    /**
     * Exact rect corners (int→float, BL/BR/TL/TR). For an identity
     * static transform the resolved quad IS these corners.
     */
    fun rectCornersPx(rect: SceneRectPx, out: FloatArray) {
        out[0] = rect.left.toFloat(); out[1] = rect.bottom.toFloat()
        out[2] = rect.right.toFloat(); out[3] = rect.bottom.toFloat()
        out[4] = rect.left.toFloat(); out[5] = rect.top.toFloat()
        out[6] = rect.right.toFloat(); out[7] = rect.top.toFloat()
    }

    /**
     * Static affine about ([pivotCx], [pivotCy]): scale, then rotate,
     * then translate. Identity static copies exactly (pinned). Safe
     * in place (each output depends on one input corner).
     */
    fun applyStaticPx(
        corners: FloatArray,
        static: SceneLayerTransform,
        pivotCx: Float,
        pivotCy: Float,
        out: FloatArray
    ) {
        val clean = static.sanitized()
        if (clean.isIdentity()) {
            for (i in 0..7) out[i] = corners[i]
            return
        }
        val scale = clean.scalePct.toFloat() / 100f
        val rad = (clean.normalizedRot().toDouble() / 180.0 * PI).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        var i = 0
        while (i < 8) {
            val lx = (corners[i] - pivotCx) * scale
            val ly = (corners[i + 1] - pivotCy) * scale
            out[i] = lx * c - ly * s + pivotCx + clean.dxPx.toFloat()
            out[i + 1] = lx * s + ly * c + pivotCy + clean.dyPx.toFloat()
            i += 2
        }
    }

    /**
     * Animation affine about ([pivotCx], [pivotCy]): the exact J3
     * `putCorner` math (scale/rotate about pivot, then translate),
     * without NDC mapping. Identity copies exactly (pinned).
     */
    fun applyAnimPx(
        corners: FloatArray,
        anim: SceneAnimTransform,
        pivotCx: Float,
        pivotCy: Float,
        out: FloatArray
    ) {
        if (anim.isIdentity()) {
            for (i in 0..7) out[i] = corners[i]
            return
        }
        val rad = (anim.rotationDeg.toDouble() / 180.0 * PI).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        var i = 0
        while (i < 8) {
            val lx = (corners[i] - pivotCx) * anim.scale
            val ly = (corners[i + 1] - pivotCy) * anim.scale
            out[i] = lx * c - ly * s + pivotCx + anim.dxPx
            out[i + 1] = lx * s + ly * c + pivotCy + anim.dyPx
            i += 2
        }
    }

    /**
     * Exact `ndcQuad` mapping for arbitrary corners (pixel-Y down,
     * NDC-Y up). Invalid canvas writes zeros (degenerate, safely
     * invisible). Safe in place.
     */
    fun cornersToNdc(corners: FloatArray, canvasW: Int, canvasH: Int, out: FloatArray) {
        if (canvasW <= 0 || canvasH <= 0) {
            for (i in 0..7) out[i] = 0f
            return
        }
        var i = 0
        while (i < 8) {
            out[i] = (corners[i] / canvasW) * 2f - 1f
            out[i + 1] = 1f - (corners[i + 1] / canvasH) * 2f
            i += 2
        }
        for (i in 0..7) {
            if (!out[i].isFinite()) out[i] = 0f
        }
    }

    /** Placed-quad center (exact for parallelograms: corner average). */
    fun quadCenterX(quad: FloatArray): Float =
        (quad[0] + quad[2] + quad[4] + quad[6]) / 4f

    fun quadCenterY(quad: FloatArray): Float =
        (quad[1] + quad[3] + quad[5] + quad[7]) / 4f

    /**
     * Full composition into [out]: static INNER about the rect center,
     * animation OUTER about the placed-quad center (skipped when null
     * or identity; static-identity takes the legacy rect-center pivot,
     * so J3 corner math reproduces exactly — same pivot, same ops).
     * Identity/static+null reproduces [rectCornersPx] exactly.
     */
    fun resolveComposedPx(
        rect: SceneRectPx,
        static: SceneLayerTransform,
        anim: SceneAnimTransform?,
        out: FloatArray
    ) {
        resolveComposedPx(
            rect, static,
            (rect.left + rect.right).toFloat() / 2f,
            (rect.top + rect.bottom).toFloat() / 2f,
            anim, out
        )
    }

    /**
     * [resolveComposedPx] with an explicit static pivot: sub-rects
     * (video content) ride the style frame by pivoting static on the
     * ANCHOR center while animation still evaluates about its own
     * (placed) center. The static-identity branch keeps the legacy
     * rect-center anim pivot (J3-exact, including for sub-rects).
     */
    fun resolveComposedPx(
        rect: SceneRectPx,
        static: SceneLayerTransform,
        staticPivotCx: Float,
        staticPivotCy: Float,
        anim: SceneAnimTransform?,
        out: FloatArray
    ) {
        rectCornersPx(rect, out)
        val clean = static.sanitized()
        applyStaticPx(out, clean, staticPivotCx, staticPivotCy, out)
        if (anim != null && !anim.isIdentity()) {
            if (clean.isIdentity()) {
                // Legacy-exact J3 pivot (same ints, same ops).
                applyAnimPx(
                    out, anim,
                    (rect.left + rect.right).toFloat() / 2f,
                    (rect.top + rect.bottom).toFloat() / 2f,
                    out
                )
            } else {
                // Animation plays about the placed (home) center.
                applyAnimPx(out, anim, quadCenterX(out), quadCenterY(out), out)
            }
        }
    }

    /** [resolveComposedPx] plus the exact NDC mapping. */
    fun resolveComposedNdc(
        rect: SceneRectPx,
        static: SceneLayerTransform,
        anim: SceneAnimTransform?,
        canvasW: Int,
        canvasH: Int,
        out: FloatArray
    ) {
        resolveComposedPx(rect, static, anim, out)
        cornersToNdc(out, canvasW, canvasH, out)
    }

    /**
     * Draw frame derived FROM [quad]: corner-average center (exact),
     * edge-length half extents, edge-angle rotation. Degenerate or
     * non-finite quads yield a zero frame (invisible, never a crash).
     */
    fun drawFrameFromQuad(quad: FloatArray): SceneDrawFrame {
        val cx = quadCenterX(quad)
        val cy = quadCenterY(quad)
        val ex = quad[2] - quad[0]
        val ey = quad[3] - quad[1]
        val fx = quad[4] - quad[0]
        val fy = quad[5] - quad[1]
        val halfW = sqrt(ex * ex + ey * ey) / 2f
        val halfH = sqrt(fx * fx + fy * fy) / 2f
        val rot = atan2(ey.toDouble(), ex.toDouble()).toFloat() * 180f / PI.toFloat()
        if (!cx.isFinite() || !cy.isFinite() || !halfW.isFinite() ||
            !halfH.isFinite() || !rot.isFinite()
        ) {
            return SceneDrawFrame(0f, 0f, 0f, 0f, 0f)
        }
        return SceneDrawFrame(cx, cy, halfW, halfH, rot)
    }

    /**
     * Frame back to corners (BL/BR/TL/TR): the parity-test inverse of
     * [drawFrameFromQuad] — frame→corners must reproduce the quad.
     */
    fun frameCornersPx(frame: SceneDrawFrame, out: FloatArray) {
        val rad = (frame.rotDeg.toDouble() / 180.0 * PI).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        // Local corners (Y down): BL(-hw,+hh) BR(+hw,+hh) TL(-hw,-hh) TR(+hw,-hh).
        val lx = floatArrayOf(-frame.halfW, frame.halfW, -frame.halfW, frame.halfW)
        val ly = floatArrayOf(frame.halfH, frame.halfH, -frame.halfH, -frame.halfH)
        for (k in 0..3) {
            out[k * 2] = lx[k] * c - ly[k] * s + frame.cx
            out[k * 2 + 1] = lx[k] * s + ly[k] * c + frame.cy
        }
    }

    /**
     * Point-in-convex-quad (same-side test over BL→BR→TR→TL edges,
     * boundary-inclusive with epsilon). Never throws.
     */
    fun quadContainsPx(quad: FloatArray, x: Float, y: Float): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        for (i in quad.indices) {
            if (!quad[i].isFinite()) return false
        }
        // Edge order around the quad: BL(0) → BR(1) → TR(3) → TL(2) → BL.
        val order = intArrayOf(0, 1, 3, 2)
        var sign = 0
        for (e in 0..3) {
            val ax = quad[order[e] * 2]
            val ay = quad[order[e] * 2 + 1]
            val bx = quad[order[(e + 1) % 4] * 2]
            val by = quad[order[(e + 1) % 4] * 2 + 1]
            val cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax)
            if (cross > 1e-6f) {
                if (sign < 0) return false
                sign = 1
            } else if (cross < -1e-6f) {
                if (sign > 0) return false
                sign = -1
            }
        }
        return sign != 0
    }

    /**
     * Front-first pick: [drawOrder] runs back-to-front (resolve
     * order), so the LAST containing quad wins. Null on miss.
     */
    fun pickTopmost(drawOrder: List<ScenePickQuad>, x: Float, y: Float): String? {
        for (i in drawOrder.size - 1 downTo 0) {
            if (quadContainsPx(drawOrder[i].quadPx, x, y)) return drawOrder[i].id
        }
        return null
    }
}
