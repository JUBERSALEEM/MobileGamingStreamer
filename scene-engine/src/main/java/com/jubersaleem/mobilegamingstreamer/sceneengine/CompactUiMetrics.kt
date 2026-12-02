package com.jubersaleem.mobilegamingstreamer.sceneengine

import kotlin.math.ceil
import kotlin.math.round

/** Visual density only: never applied to touch bounds, display density, fontScale or canvas geometry. */
object CompactUiMetrics {
    const val MIN_TOUCH_DP = 48f
    const val PRESS_MS = 100
    fun space(value: Float): Float = when {
        value <= 4f -> value
        value <= 8f -> value - 1f
        else -> round(value * 0.8f)
    }
    fun corner(value: Float): Float = if (value <= 8f) value else round(value * 0.8f)
    fun text(value: Float): Float = when {
        value <= 12f -> value // Never shrink existing captions or micro-labels.
        value < 16f -> value - 0.5f
        else -> round(value * 0.9f * 2f) / 2f
    }
    fun line(value: Float): Float = if (value <= 16f) value else ceil(value * 0.9f)
}
