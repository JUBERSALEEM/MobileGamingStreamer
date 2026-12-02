package com.arcstream.studio.engine

/** SDR YUV420 conversion. Preserve the decoder's range/matrix, not a hard-coded green/purple cast. */
internal object VideoPixelColor {
    fun argb(y: Int, uByte: Int, vByte: Int, bt709: Boolean, fullRange: Boolean): Int {
        val yy = (y - if (fullRange) 0 else 16).coerceAtLeast(0)
        val u = uByte - 128; val v = vByte - 128
        val gain = if (fullRange) 256 else 298
        val rv = if (fullRange) { if (bt709) 403 else 359 } else if (bt709) 459 else 409
        val gu = if (fullRange) { if (bt709) 48 else 88 } else if (bt709) 55 else 100
        val gv = if (fullRange) { if (bt709) 120 else 183 } else if (bt709) 136 else 208
        val bu = if (fullRange) { if (bt709) 475 else 454 } else if (bt709) 541 else 516
        val r = ((gain * yy + rv * v + 128) shr 8).coerceIn(0, 255)
        val g = ((gain * yy - gu * u - gv * v + 128) shr 8).coerceIn(0, 255)
        val b = ((gain * yy + bu * u + 128) shr 8).coerceIn(0, 255)
        return (255 shl 24) or (r shl 16) or (g shl 8) or b
    }
}
