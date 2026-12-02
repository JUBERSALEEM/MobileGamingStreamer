package com.jubersaleem.mobilegamingstreamer.sceneengine

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer

/** Probe once rather than assuming the platform's native ARGB_8888 byte order.
 * Some render backends expose BGRA. Those must retain explicit ARGB conversion;
 * raw-copying RGBA into them swaps red and blue. No per-frame probing/allocation.
 */
internal object BitmapPixelLayout {
    val acceptsRgba: Boolean by lazy {
        val probe = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            probe.setPixel(0, 0, Color.RED)
            val bytes = ByteBuffer.allocateDirect(4)
            probe.copyPixelsToBuffer(bytes)
            bytes.get(0) == 0xFF.toByte() && bytes.get(1) == 0.toByte() &&
                bytes.get(2) == 0.toByte() && bytes.get(3) == 0xFF.toByte()
        } finally { probe.recycle() }
    }
}
