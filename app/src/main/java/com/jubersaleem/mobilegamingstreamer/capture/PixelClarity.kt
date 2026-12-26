package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Shared, resolution-aware pixel crispness kernel for every broadcast path
 * (independent dual output, shared scene compositor, classic display).
 *
 * Why this exists: Android's MediaProjection VirtualDisplay mirrors the phone's
 * physical panel (often 1080p-class). Rendering that capture into a 2K/1440p
 * canvas with plain `GL_LINEAR` produces a soft bilinear upscale, so the stream
 * looks like blurry 1080p even at high bitrate. A small, halo-clamped luminance
 * unsharp mask at the OUTPUT pixel grid restores edge definition without
 * shifting colors, ringing flat UI, or changing the bitrate ceiling.
 *
 * Pure Kotlin (no Android types) so the arithmetic is JVM-testable; the GPU
 * fragment shaders mirror [clampDelta] and [texelStep] exactly.
 */
object PixelClarity {
    /** Unsharp strength applied to (center - 4-neighbour average) luma. */
    const val UNSHARP_STRENGTH = 0.45f

    /** Neighbour offset in OUTPUT pixels; ~1.5 px suits both native and 2x upscale. */
    const val RADIUS_OUTPUT_PX = 1.5f

    /** Symmetric halo clamp in normalized luma units. */
    const val LUMA_DELTA_CLAMP = 0.06f

    /** BT.709 luma weights shared with EnhancedSdrFilterRender. */
    const val LUMA_R = 0.2126f
    const val LUMA_G = 0.7152f
    const val LUMA_B = 0.0722f

    /** UV step for one neighbour tap given the destination width/height in pixels. */
    fun texelStep(outputPixels: Int): Float =
        if (outputPixels > 0) RADIUS_OUTPUT_PX / outputPixels.toFloat() else 0f

    /** Halo-clamped positive or negative luma correction. */
    fun clampDelta(delta: Float): Float = delta.coerceIn(-LUMA_DELTA_CLAMP, LUMA_DELTA_CLAMP)

    /**
     * Pure luma unsharp correction for one pixel, matching the GLSL in
     * OutputGlProgram and DirectSceneGlRenderer.
     */
    fun lumaCorrection(centerLuma: Float, neighborLumas: FloatArray, strength: Float = UNSHARP_STRENGTH): Float {
        require(neighborLumas.size == 4) { "unsharp kernel expects 4 cardinal neighbours" }
        val average = neighborLumas.sum() / 4f
        return clampDelta((centerLuma - average) * strength)
    }

    /** Effective sharpness floor for the optional SDR filter's live installation. */
    fun sharpnessFloor(requested: Float): Float = maxOf(requested, UNSHARP_STRENGTH)
}
