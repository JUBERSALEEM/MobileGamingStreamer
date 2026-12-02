package com.jubersaleem.mobilegamingstreamer.scene

import com.jubersaleem.mobilegamingstreamer.capture.OutputTransform
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode

/** Compatibility bridge, not a second capture producer or storage authority.
 * Existing integer placement remains exact; normalized geometry describes that
 * same placement for future editor/plan consumers. No legacy crop is reset.
 */
internal data class SceneCapturePlan(
    val viewport: OutputTransform.Rect,
    val window: SceneSourceWindow,
    val normalizedBox: SceneFractionBox
) {
    /** Crop before the producer matrix. The producer owns the OES flip/insets. */
    fun producerCrop(): FloatArray = floatArrayOf(window.left.toFloat(),
        (1.0 - window.bottom).toFloat(), window.width.toFloat(), window.height.toFloat())
}

internal object SceneCapturePlanBridge {
    fun resolve(sourceWidth: Int, sourceHeight: Int, outputWidth: Int, outputHeight: Int,
        scaling: ScalingMode, cropPanPercent: Int, cropTiltPercent: Int,
        screenLayout: SceneScreenLayout = SceneScreenLayout()): SceneCapturePlan? {
        if (!screenLayout.isLegacy) return SceneScreenLayoutResolver.resolve(screenLayout,
            sourceWidth, sourceHeight, outputWidth, outputHeight)
        val result = OutputTransform.resolve(sourceWidth, sourceHeight, outputWidth, outputHeight,
            scaling, cropPanPercent = cropPanPercent, cropTiltPercent = cropTiltPercent)
        val placement = (result as? OutputTransform.Result.Success)?.placement ?: return null
        val dest = placement.destination
        val crop = placement.sourceCrop
        if (dest.isEmpty || crop.isEmpty) return null
        return SceneCapturePlan(dest,
            SceneSourceWindow(crop.left.toDouble() / sourceWidth, crop.top.toDouble() / sourceHeight,
                crop.right.toDouble() / sourceWidth, crop.bottom.toDouble() / sourceHeight),
            SceneFractionBox(dest.left.toDouble() / outputWidth, dest.top.toDouble() / outputHeight,
                dest.width.toDouble() / outputWidth, dest.height.toDouble() / outputHeight))
    }
}
