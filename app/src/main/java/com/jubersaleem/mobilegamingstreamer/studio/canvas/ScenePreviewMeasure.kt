package com.jubersaleem.mobilegamingstreamer.studio.canvas

data class ArcstreamPreviewSize(val width: Float, val height: Float)

/** Aspect-fit in available bounds. Rejects non-finite/invalid geometry. */
fun arcstreamPreviewMeasure(availableWidth: Float, availableHeight: Float, aspectRatio: Float): ArcstreamPreviewSize {
    require(availableWidth.isFinite() && availableHeight.isFinite() && aspectRatio.isFinite())
    require(availableWidth >= 0f && availableHeight >= 0f && aspectRatio > 0f)
    val width = minOf(availableWidth, availableHeight * aspectRatio)
    return ArcstreamPreviewSize(width, width / aspectRatio)
}
