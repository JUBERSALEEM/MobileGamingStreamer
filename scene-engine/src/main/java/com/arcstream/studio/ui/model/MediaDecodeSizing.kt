package com.arcstream.studio.ui.model

/** Power-of-two BitmapFactory subsampling that keeps the decoded long edge at or below [maxEdge]. */
object MediaDecodeSizing {
    fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        if (width <= 0 || height <= 0 || maxEdge <= 0) return 1
        val longest = maxOf(width, height).toLong()
        var sample = 1
        while ((longest + sample - 1L) / sample > maxEdge.toLong() && sample <= Int.MAX_VALUE / 2) {
            sample *= 2
        }
        return sample
    }
}
