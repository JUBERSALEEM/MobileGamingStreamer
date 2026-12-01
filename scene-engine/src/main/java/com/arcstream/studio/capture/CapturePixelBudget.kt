package com.arcstream.studio.capture

/** Source pixels are never invented; only downsample when the explicit consumer budget requires it.
 * The encoder surface keeps its exact configured dimensions independently of the source aspect.
 */
internal fun capturePixelSize(width: Int, height: Int, maxLongEdge: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val budget = maxLongEdge.coerceIn(2, 3840)
    val scale = minOf(1.0, budget.toDouble() / maxOf(width, height))
    return (width * scale).toInt().coerceAtLeast(2) to (height * scale).toInt().coerceAtLeast(2)
}
