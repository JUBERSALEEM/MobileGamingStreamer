package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.cos
import kotlin.math.sin

/** Pure geometry shared by native composition and regression tests. Top-left scene coordinates. */
internal object DirectSceneGeometry {
    data class Clip(val x: Int, val y: Int, val width: Int, val height: Int)
    fun clip(left: Float, top: Float, right: Float, bottom: Float, width: Int, height: Int): Clip {
        val l = floor(left).toInt().coerceIn(0, width)
        val r = ceil(right).toInt().coerceIn(0, width)
        val t = floor(top).toInt().coerceIn(0, height)
        val b = ceil(bottom).toInt().coerceIn(0, height)
        return Clip(l, height - b, (r - l).coerceAtLeast(0), (b - t).coerceAtLeast(0))
    }
    fun vertices(left: Float, top: Float, right: Float, bottom: Float, width: Int, height: Int,
        rotation: Float, cx: Float, cy: Float): FloatArray {
        return writeVertices(FloatArray(8), left, top, right, bottom, width, height, rotation, cx, cy)
    }

    /** Caller-owned scratch; never retained. Same geometry without a per-quad array. */
    fun writeVertices(result: FloatArray, left: Float, top: Float, right: Float, bottom: Float,
        width: Int, height: Int, rotation: Float, cx: Float, cy: Float): FloatArray {
        require(result.size == 8)
        val radians = Math.toRadians(rotation.toDouble())
        val c = cos(radians).toFloat(); val s = sin(radians).toFloat()
        result[0] = left; result[1] = top; result[2] = right; result[3] = top
        result[4] = left; result[5] = bottom; result[6] = right; result[7] = bottom
        for (i in result.indices step 2) {
            val x = result[i] - cx; val y = result[i + 1] - cy
            result[i] = (cx + c * x - s * y) * 2f / width - 1f
            result[i + 1] = 1f - (cy + s * x + c * y) * 2f / height
        }
        return result
    }
}
