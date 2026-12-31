package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Shared, resolution-aware pixel crispness kernel for every broadcast path
 * (independent dual output, shared scene compositor, classic display).
 *
 * Why this exists: Android's MediaProjection VirtualDisplay mirrors the phone's
 * physical panel (often 1080p-class). Rendering that capture into a 2K/1440p
 * canvas with plain `GL_LINEAR` produces a soft bilinear upscale, so the stream
 * looks like blurry 1080p even at high bitrate. A small, smoothly saturated
 * luminance unsharp mask at the OUTPUT pixel grid restores edge definition
 * without shifting colors, hard halo steps, or changing the bitrate ceiling.
 *
 * SINGLE-PASS CONTRACT: the compositor ([OutputGlProgram] producer draw or
 * [DirectSceneGlRenderer] OES screen draw) applies this kernel exactly ONCE.
 * Downstream stages — [IsolatedEncoderSurface]'s 1:1 consumer blit and
 * [EnhancedSdrFilterRender] — must be clarity-neutral on those paths: stacking
 * two unsharp passes doubles overshoot (up to ±0.117 luma) and turns bright,
 * high-motion game effects into ringing macroblocks on the receiver.
 *
 * Pure Kotlin (no Android types) so the arithmetic is JVM-testable; the GPU
 * fragment shaders mirror [clampDelta] and [texelStep] exactly.
 */
object PixelClarity {
    /** Unsharp strength applied to (center - 4-neighbour average) luma. */
    const val UNSHARP_STRENGTH = 0.45f

    /** Neighbour offset in OUTPUT pixels; ~1.5 px suits both native and 2x upscale. */
    const val RADIUS_OUTPUT_PX = 1.5f

    /** Symmetric halo ceiling in normalized luma units (asymptote, never hard-clipped). */
    const val LUMA_DELTA_CLAMP = 0.06f

    /** BT.709 luma weights shared with EnhancedSdrFilterRender. */
    const val LUMA_R = 0.2126f
    const val LUMA_G = 0.7152f
    const val LUMA_B = 0.0722f

    /** UV step for one neighbour tap given the destination width/height in pixels. */
    fun texelStep(outputPixels: Int): Float =
        if (outputPixels > 0) RADIUS_OUTPUT_PX / outputPixels.toFloat() else 0f

    /**
     * UV step when only [uvSpan] of the source texture is mapped onto
     * [outputPixels]. Multi-stream portrait FILL/FIT draws a 16:9 capture into
     * a 9:16 portrait canvas (or vice versa), so the screen quad uses only
     * 0.26-0.46 of the texture's UV range. Applying the full-UV step there
     * made the unsharp kernel 2-4x too weak in one axis and too strong in the
     * other: soft "2K looks like 1080p" gameplay plus halo splashing on bright
     * edges. Scaling by the real UV span keeps the radius isotropic in OUTPUT
     * pixels on every crop and orientation.
     */
    fun texelStep(outputPixels: Int, uvSpan: Float): Float =
        texelStep(outputPixels) * uvSpan.coerceIn(0f, 1f)

    /** Same conversion for fractional drawn pixel extents (scene quads). */
    fun texelStep(outputPixels: Float, uvSpan: Float): Float =
        if (outputPixels > 0f) RADIUS_OUTPUT_PX / outputPixels * uvSpan.coerceIn(0f, 1f) else 0f

    /** Symmetric, monotonic saturation of one unsharp luma delta. */
    fun clampDelta(raw: Float): Float = raw / (1f + kotlin.math.abs(raw) / LUMA_DELTA_CLAMP)

    /** Pure equivalent of the GPU 4-neighbour luminance unsharp kernel. */
    fun lumaCorrection(center: Float, neighbours: FloatArray): Float {
        require(neighbours.size == 4) { "unsharp kernel needs 4 neighbours" }
        val average = (neighbours[0] + neighbours[1] + neighbours[2] + neighbours[3]) * 0.25f
        return clampDelta((center - average) * UNSHARP_STRENGTH)
    }

    fun sharpnessFloor(configured: Float): Float = configured.takeIf { it > 0f } ?: UNSHARP_STRENGTH
}
