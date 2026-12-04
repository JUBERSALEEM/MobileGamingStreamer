package com.jubersaleem.mobilegamingstreamer.sceneengine

import java.nio.ByteBuffer

/** Bulk RGBA packing for native Bitmap.copyPixelsFromBuffer, with no per-pixel Kotlin loop.
 * Does not change channel order; caller must check BitmapPixelLayout before native copy.
 * Never reads padding after the last row, nor changes the Image plane's cursor.
 */
internal fun packRgbaRows(input: ByteBuffer, width: Int, height: Int, rowStride: Int, output: ByteBuffer): ByteBuffer {
    require(width > 0 && height > 0)
    val bytes = Math.multiplyExact(width, 4)
    val total = Math.multiplyExact(bytes, height)
    require(rowStride >= bytes && output.capacity() >= total)
    val source = input.duplicate()
    val start = source.position()
    require(start.toLong() + (height - 1L) * rowStride + bytes <= source.limit())
    output.clear()
    if (rowStride == bytes) {
        source.limit(start + total)
        output.put(source)
    } else {
        for (y in 0 until height) {
            val offset = start + y * rowStride
            source.limit(input.limit())
            source.position(offset)
            source.limit(offset + bytes)
            output.put(source)
        }
    }
    output.flip()
    return output
}
