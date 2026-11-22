package com.jubersaleem.mobilegamingstreamer.scene

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * K4 inspector core: numeric + handle editing of the K3 static
 * transform home. Pure Kotlin: no Android, threads, or I/O.
 *
 * The inspector edits the STATIC home ([SceneLayerTransform]) only.
 * Animation still composes OUTER at resolve time (K3
 * [SceneTransformResolve.resolveComposedPx]) and scene transitions
 * are untouched — so inspector writes flow through the exact same
 * preview/GL path as drag writes (parity by construction, pinned by
 * test). X/Y are the resolved HOME CENTER in reference-canvas
 * pixels; W/H are the resolved home-frame edge lengths (scale is
 * uniform, so aspect is always preserved — W/H are one degree of
 * freedom, see [transformForSize]).
 *
 * Canvas handles ([SceneInspectorHandle]) mark the resolved quad
 * corners plus a rotation handle above the frame top edge. Hit-test
 * radius is supplied by the caller in canvas pixels (screen touch
 * size mapped through the editor viewport), so handles stay
 * tappable under any zoom/pan.
 */

/** Screen-space handle touch radius (px) the caller maps to canvas. */
internal const val INSPECTOR_HANDLE_TOUCH_PX = 28f

/** Base gap (canvas px) between the frame top edge and rotate handle. */
internal const val INSPECTOR_ROTATE_GAP_PX = 48f

/** Canvas handle identity: four quad corners + the rotate handle. */
internal enum class SceneInspectorHandle {
    CORNER_BL,
    CORNER_BR,
    CORNER_TL,
    CORNER_TR,
    ROTATE
}

/**
 * Handle geometry in canvas pixels: resolved quad corners
 * (BL/BR/TL/TR) + rotate-handle point + frame top-center (the
 * connector-line anchor).
 */
internal data class SceneHandleLayout(
    val cornersPx: FloatArray,
    val rotateXPx: Float,
    val rotateYPx: Float,
    val topCenterXPx: Float,
    val topCenterYPx: Float
)

/** Pure inspector math for numeric fields and canvas handles. */
internal object SceneInspector {
    /**
     * Static home quad for ([rect], [transform]) — animation-free by
     * design (the inspector edits the home; motion plays around it).
     */
    fun homeQuad(rect: SceneRectPx, transform: SceneLayerTransform, out: FloatArray) {
        SceneTransformResolve.resolveComposedPx(rect, transform.sanitized(), null, out)
    }

    /** Resolved home-frame width/height (edge lengths, exact). */
    fun homeSizePx(quadPx: FloatArray): Pair<Float, Float> {
        val ex = quadPx[2] - quadPx[0]
        val ey = quadPx[3] - quadPx[1]
        val fx = quadPx[4] - quadPx[0]
        val fy = quadPx[5] - quadPx[1]
        return Pair(sqrt(ex * ex + ey * ey), sqrt(fx * fx + fy * fy))
    }

    /**
     * Moves the home center to ([cx], [cy]): the offset is the delta
     * from the ANCHOR center (affine about the anchor center keeps
     * center + translation exact under any scale/rotation), so a
     * drag-written transform round-trips through here bit-for-bit
     * (no numeric/drag jumps — pinned).
     */
    fun transformForCenter(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        cx: Float,
        cy: Float
    ): SceneLayerTransform {
        if (!cx.isFinite() || !cy.isFinite()) return current.clamped()
        val anchorCx = (rect.left + rect.right).toFloat() / 2f
        val anchorCy = (rect.top + rect.bottom).toFloat() / 2f
        return current.copy(
            dxPx = (cx - anchorCx).roundToInt(),
            dyPx = (cy - anchorCy).roundToInt()
        ).clamped()
    }

    /**
     * Uniform scale from the edited W/H: aspect-locked (one degree of
     * freedom), so WHICHEVER dimension changed wins; width wins ties;
     * unchanged keeps the current scale exactly (no-op apply never
     * perturbs the transform — pinned).
     */
    fun transformForSize(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        wPx: Int,
        hPx: Int
    ): SceneLayerTransform {
        val baseW = (rect.right - rect.left).toFloat()
        val baseH = (rect.bottom - rect.top).toFloat()
        if (baseW <= 0f || baseH <= 0f) return current.clamped()
        val clean = current.sanitized()
        val quad = FloatArray(8)
        homeQuad(rect, clean, quad)
        val (cw, ch) = homeSizePx(quad)
        val fromW = if (wPx != cw.roundToInt() && wPx > 0) wPx.toFloat() / baseW else null
        val fromH = if (hPx != ch.roundToInt() && hPx > 0) hPx.toFloat() / baseH else null
        val ratio = fromW ?: fromH ?: (clean.scalePct.toFloat() / 100f)
        if (!ratio.isFinite() || ratio <= 0f) return current.clamped()
        return current.copy(scalePct = (ratio * 100f).roundToInt()).clamped()
    }

    /**
     * One-shot frame write (size first — scale about the anchor
     * center preserves the home center — then center). A single
     * activity write; the setter clamps again defensively.
     */
    fun transformForFrame(
        rect: SceneRectPx,
        current: SceneLayerTransform,
        cx: Float,
        cy: Float,
        wPx: Int,
        hPx: Int
    ): SceneLayerTransform =
        transformForCenter(rect, transformForSize(rect, current, wPx, hPx), cx, cy)

    /** Direct scale write (sliders/steppers), bounds-clamped. */
    fun transformForScale(current: SceneLayerTransform, pct: Int): SceneLayerTransform =
        current.copy(scalePct = pct).clamped()

    /** Direct rotation write; any int normalizes to 0..359. */
    fun transformForRotation(current: SceneLayerTransform, deg: Int): SceneLayerTransform =
        current.copy(rotDeg = deg).clamped()

    /**
     * Safe inspector-int parse: garbage/blank/overflow degrades to
     * [fallback], otherwise clamped to [min]/[max]. Never throws.
     */
    fun parseInt(text: String, min: Int, max: Int, fallback: Int): Int =
        text.trim().toIntOrNull()?.coerceIn(min, max) ?: fallback.coerceIn(min, max)

    /**
     * Selection resolution: the selected id survives only while its
     * layer exists (deletion/unavailability clears safely — pinned).
     */
    fun resolveSelection(layerIds: List<String>, selectedId: String?): String? =
        if (selectedId != null && layerIds.contains(selectedId)) selectedId else null

    /**
     * Handle layout for a resolved home quad: corners ride the quad,
     * the rotate handle floats above the frame top edge along the
     * quad's up axis (half-height-scaled gap + base). Degenerate
     * quads yield the zero layout (handles hidden, never thrown).
     */
    fun handleLayout(quadPx: FloatArray): SceneHandleLayout {
        for (v in quadPx) {
            if (!v.isFinite()) return SceneHandleLayout(FloatArray(8), 0f, 0f, 0f, 0f)
        }
        val corners = quadPx.copyOf()
        val botCx = (quadPx[0] + quadPx[2]) / 2f
        val botCy = (quadPx[1] + quadPx[3]) / 2f
        val topCx = (quadPx[4] + quadPx[6]) / 2f
        val topCy = (quadPx[5] + quadPx[7]) / 2f
        var ux = topCx - botCx
        var uy = topCy - botCy
        val len = sqrt(ux * ux + uy * uy)
        if (len.isFinite() && len > 1e-6f) {
            ux /= len
            uy /= len
        } else {
            ux = 0f
            uy = -1f
        }
        val fx = quadPx[4] - quadPx[0]
        val fy = quadPx[5] - quadPx[1]
        val halfH = sqrt(fx * fx + fy * fy) / 2f
        val gap = (if (halfH.isFinite()) halfH * 0.5f else 0f) + INSPECTOR_ROTATE_GAP_PX
        return SceneHandleLayout(corners, topCx + ux * gap, topCy + uy * gap, topCx, topCy)
    }

    /**
     * Front-first handle pick at canvas ([x], [y]): ROTATE wins ties
     * (one spot vs four corners — corners-first would make it
     * unhittable at low zoom), then BL/BR/TL/TR. Null on miss or
     * non-positive radius.
     */
    fun hitHandle(
        layout: SceneHandleLayout,
        x: Float,
        y: Float,
        radiusPx: Float
    ): SceneInspectorHandle? {
        if (!x.isFinite() || !y.isFinite()) return null
        if (!radiusPx.isFinite() || radiusPx <= 0f) return null
        if (!layout.rotateXPx.isFinite() || !layout.rotateYPx.isFinite()) return null
        val r2 = radiusPx * radiusPx
        fun near(px: Float, py: Float): Boolean {
            if (!px.isFinite() || !py.isFinite()) return false
            val dx = px - x
            val dy = py - y
            return dx * dx + dy * dy <= r2
        }
        if (near(layout.rotateXPx, layout.rotateYPx)) return SceneInspectorHandle.ROTATE
        val c = layout.cornersPx
        if (near(c[0], c[1])) return SceneInspectorHandle.CORNER_BL
        if (near(c[2], c[3])) return SceneInspectorHandle.CORNER_BR
        if (near(c[4], c[5])) return SceneInspectorHandle.CORNER_TL
        if (near(c[6], c[7])) return SceneInspectorHandle.CORNER_TR
        return null
    }

    /**
     * Uniform scale for a corner drag: pointer distance from the
     * center vs the gesture-start corner distance, times the start
     * scale. Absolute (snapshot-based, no drift); degenerate start
     * keeps the start scale.
     */
    fun scaleForCornerDrag(
        centerX: Float,
        centerY: Float,
        cornerStartX: Float,
        cornerStartY: Float,
        startScalePct: Int,
        px: Float,
        py: Float
    ): Int {
        if (!px.isFinite() || !py.isFinite()) return startScalePct.coerceIn(1, 400)
        val dx0 = cornerStartX - centerX
        val dy0 = cornerStartY - centerY
        val dx1 = px - centerX
        val dy1 = py - centerY
        val d0 = sqrt(dx0 * dx0 + dy0 * dy0)
        val d1 = sqrt(dx1 * dx1 + dy1 * dy1)
        if (!d0.isFinite() || !d1.isFinite() || d0 <= 1e-6f) {
            return startScalePct.coerceIn(1, 400)
        }
        return (startScalePct.toFloat() * (d1 / d0)).roundToInt().coerceIn(1, 400)
    }

    /** Y-down pointer angle about a center (atan2 degrees). */
    fun pointerAngleDeg(cx: Float, cy: Float, px: Float, py: Float): Float =
        (atan2((py - cy).toDouble(), (px - cx).toDouble()) * 180.0 / PI).toFloat()

    /**
     * Rotation for a rotate-handle drag: start rotation plus the
     * pointer-angle delta about the center, normalized 0..359
     * (positive = visually clockwise, matching the K3 model and
     * `Canvas.rotate`). Absolute (snapshot-based, no drift).
     */
    fun rotationForRotateDrag(
        centerX: Float,
        centerY: Float,
        startPointerAngleDeg: Float,
        startRotDeg: Int,
        px: Float,
        py: Float
    ): Int {
        if (!px.isFinite() || !py.isFinite() || !startPointerAngleDeg.isFinite()) {
            return ((startRotDeg % 360) + 360) % 360
        }
        val delta = pointerAngleDeg(centerX, centerY, px, py) - startPointerAngleDeg
        if (!delta.isFinite()) return ((startRotDeg % 360) + 360) % 360
        val raw = (startRotDeg + delta).roundToInt()
        return ((raw % 360) + 360) % 360
    }
}
