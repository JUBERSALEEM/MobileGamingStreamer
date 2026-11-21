package com.jubersaleem.mobilegamingstreamer.scene

/**
 * H5 preview math: normalized overlay boxes for the editor canvas.
 * Pure Kotlin (the composable measures text with `Paint`, then calls
 * here). Placement reuses [SceneOverlayStack] exactly, and K3
 * animation sampling reuses the same pure [SceneAnimation] calls the
 * live GL renderer samples — so the preview cannot drift from the
 * renderer's layout or motion rules: enabled layers resolve through
 * the same [SceneOverlayStack.resolve] plus the same composed
 * static/animation evaluation; disabled layers get individual ghost
 * boxes via [SceneOverlayStack.placeRect] (shown as outlines, never
 * streamed).
 *
 * Every box carries the normalized resolved QUAD (static transform
 * and, for enabled layers, the sampled animation already composed by
 * [SceneTransformResolve]) plus the composed [ScenePreviewBox.drawAlpha].
 * The Canvas derives its draw frame from that quad via
 * [SceneTransformResolve.drawFrameFromQuad] — it never recalculates
 * geometry independently (preview↔GL parity pinned by test).
 */
internal data class ScenePreviewBox(
    val id: String,
    val zOrder: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val alpha: Float,
    val enabled: Boolean,
    /** Normalized (0..1) resolved quad, BL/BR/TL/TR corner order. */
    val quad: FloatArray = FloatArray(8),
    /** Static alpha composed with any sampled animation multiplier. */
    val drawAlpha: Float = alpha
)

internal object ScenePreviewBoxes {
    /**
     * Normalized (0..1) boxes for [layers] on a [canvasWidthPx]x
     * [canvasHeightPx] canvas, back-to-front for enabled layers with
     * disabled ghosts appended. [animElapsedMs] is milliseconds since
     * the scene animation start (same clock the live renderer ticks
     * on); resting/finished animations draw their base quad, exactly
     * like the GL path. Null when the canvas is invalid or the
     * enabled stack fails H4 resolution (the preview then shows an
     * error state instead of a wrong composition).
     */
    fun layout(
        canvasWidthPx: Int,
        canvasHeightPx: Int,
        layers: List<SceneOverlayLayerInput>,
        animElapsedMs: Long = 0L
    ): List<ScenePreviewBox>? {
        if (canvasWidthPx <= 0 || canvasHeightPx <= 0) return null
        val canvas = SceneCanvas(canvasWidthPx, canvasHeightPx)
        if (!canvas.isValid) return null
        val enabled = layers.filter { it.spec.enabled }
        val entries = SceneOverlayStack.resolve(canvas, enabled) ?: return null
        val specById = layers.associateBy({ it.spec.id }, { it.spec })
        val boxes = entries.map { entry ->
            val spec = specById[entry.id]
            val static = spec?.transform?.sanitized() ?: SceneLayerTransform.IDENTITY
            val animT = sampleAnim(spec, entry.rectPx, canvasWidthPx, canvasHeightPx, animElapsedMs)
            val quadPx = FloatArray(8)
            SceneTransformResolve.resolveComposedPx(entry.rectPx, static, animT, quadPx)
            ScenePreviewBox(
                id = entry.id,
                zOrder = entry.zOrder,
                left = entry.rectPx.left.toFloat() / canvasWidthPx,
                top = entry.rectPx.top.toFloat() / canvasHeightPx,
                right = entry.rectPx.right.toFloat() / canvasWidthPx,
                bottom = entry.rectPx.bottom.toFloat() / canvasHeightPx,
                alpha = entry.alpha,
                enabled = true,
                quad = normalizeQuad(quadPx, canvasWidthPx, canvasHeightPx),
                drawAlpha = composedAlpha(entry.alpha, animT)
            )
        }
        val ghosts = layers.filter { !it.spec.enabled }.mapNotNull { input ->
            val rect = SceneOverlayStack.placeRect(canvas, input.measuredPx, input.spec)
                ?: return@mapNotNull null
            val quadPx = FloatArray(8)
            SceneTransformResolve.resolveComposedPx(
                rect, input.spec.transform.sanitized(), null, quadPx
            )
            ScenePreviewBox(
                id = input.spec.id,
                zOrder = input.spec.zOrder,
                left = rect.left.toFloat() / canvasWidthPx,
                top = rect.top.toFloat() / canvasHeightPx,
                right = rect.right.toFloat() / canvasWidthPx,
                bottom = rect.bottom.toFloat() / canvasHeightPx,
                alpha = input.spec.alpha,
                enabled = false,
                quad = normalizeQuad(quadPx, canvasWidthPx, canvasHeightPx),
                drawAlpha = input.spec.alpha
            )
        }
        return boxes + ghosts.sortedWith(compareBy({ it.zOrder }, { it.id }))
    }

    /**
     * Samples [spec]'s animation at [animElapsedMs] (same pure calls
     * as the GL frame path: phase → ease → preset transform about the
     * anchor rect). Null when there is no animation, it rests, or it
     * samples identity (base quad draws, like the live renderer).
     */
    private fun sampleAnim(
        spec: SceneOverlaySpec?,
        rect: SceneRectPx,
        canvasW: Int,
        canvasH: Int,
        animElapsedMs: Long
    ): SceneAnimTransform? {
        val anim = spec?.animation ?: return null
        val phase = SceneAnimation.phaseAt(anim, animElapsedMs) ?: return null
        val t = SceneAnimation.transformFor(
            anim.preset, SceneAnimation.ease(anim.easing, phase.phase01),
            rect, canvasW, canvasH
        )
        if (t.isIdentity()) return null
        return t
    }

    private fun composedAlpha(alpha: Float, animT: SceneAnimTransform?): Float =
        if (animT == null) alpha else (alpha * animT.alphaMul).coerceIn(0f, 1f)

    private fun normalizeQuad(quadPx: FloatArray, canvasW: Int, canvasH: Int): FloatArray {
        val out = FloatArray(8)
        var i = 0
        while (i < 8) {
            out[i] = quadPx[i] / canvasW.toFloat()
            out[i + 1] = quadPx[i + 1] / canvasH.toFloat()
            i += 2
        }
        return out
    }
}
