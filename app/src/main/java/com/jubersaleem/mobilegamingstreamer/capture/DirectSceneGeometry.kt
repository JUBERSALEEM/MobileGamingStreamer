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
        val radians = Math.toRadians(rotation.toDouble())
        val c = cos(radians).toFloat(); val s = sin(radians).toFloat()
        val result = floatArrayOf(left, top, right, top, left, bottom, right, bottom)
        for (i in result.indices step 2) {
            val x = result[i] - cx; val y = result[i + 1] - cy
            result[i] = (cx + c * x - s * y) * 2f / width - 1f
            result[i + 1] = 1f - (cy + s * x + c * y) * 2f / height
        }
        return result
    }
}
