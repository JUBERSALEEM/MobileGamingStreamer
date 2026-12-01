package com.arcstream.studio.engine

/** Scales decoded animation frames down without upscaling or changing their aspect ratio. */
internal fun animatedFrameSize(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
    require(width > 0 && height > 0 && maxEdge > 0)
    val scale = minOf(1.0, maxEdge.toDouble() / maxOf(width, height))
    return ((width * scale).toInt().coerceAtLeast(1)) to
        ((height * scale).toInt().coerceAtLeast(1))
}
