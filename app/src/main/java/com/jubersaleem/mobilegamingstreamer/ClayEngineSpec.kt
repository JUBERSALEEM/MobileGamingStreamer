package com.jubersaleem.mobilegamingstreamer

/** Opaque cushion geometry. Pure Kotlin rules; no Glass/Neu optics or platform APIs. */
internal object ClayEngineSpec {
    const val LILAC_ARGB: Long = 0xFFE4D4FF
    const val PERIWINKLE_ARGB: Long = 0xFFD5DFFF
    const val BLUSH_ARGB: Long = 0xFFF1D4F6
    data class Recipe(val dropDp: Float, val featherDp: Float, val bevelDp: Float,
        val highlight: Float, val shade: Float, val pressure: Float)

    fun resolve(level: Int, dark: Boolean, action: Boolean, inset: Boolean,
        pressed: Float, lift: Boolean): Recipe {
        val pressure = if (inset) 1f else pressed.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val depth = when (level.coerceIn(0, 2)) { 0 -> 2f; 1 -> 5f; else -> 9f }
        return Recipe(
            dropDp = depth * (if (lift) 1.2f else 1f) * (1f - pressure * .75f),
            featherDp = depth * 2.3f,
            bevelDp = depth + 5f,
            highlight = if (dark) .10f else if (action) .12f else .62f,
            shade = if (dark) .30f else if (action) .22f else .28f,
            pressure = pressure
        )
    }
}

/** Explicit per-card subtones, not random colours tied to scroll position. */
enum class ClaySubtone { LAVENDER, PERIWINKLE, BLUSH }
