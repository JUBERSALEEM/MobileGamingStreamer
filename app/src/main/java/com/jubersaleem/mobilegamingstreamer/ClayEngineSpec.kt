package com.jubersaleem.mobilegamingstreamer

/** Opaque cushion geometry. Pure Kotlin rules; no Glass/Neu optics or platform APIs. */
internal object ClayEngineSpec {
    const val LILAC_ARGB: Long = 0xFFE4D4FF
    const val PERIWINKLE_ARGB: Long = 0xFFD5DFFF
    const val BLUSH_ARGB: Long = 0xFFF1D4F6
    data class Recipe(val dropDp: Float, val featherDp: Float, val bevelDp: Float,
        val highlight: Float, val shade: Float, val pressure: Float)

    /** Reference-inspired extrusion; pressure compresses it without changing layout. */
    fun darkExtrusionDp(level: Int, pressure: Float): Float {
        val depth = when (level.coerceIn(0, 2)) { 0 -> 3f; 1 -> 6f; else -> 11f }
        val safePressure = pressure.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        return depth * (1f - safePressure * .75f)
    }

    fun resolve(level: Int, dark: Boolean, action: Boolean, inset: Boolean,
        pressed: Float, lift: Boolean): Recipe {
        val pressure = if (inset) 1f else pressed.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val depth = when (level.coerceIn(0, 2)) { 0 -> 1.5f; 1 -> 3f; else -> 6f }
        // Dark clay uses a wider bevel band and a much stronger lit-top / shaded-bottom
        // contrast than light, so the 3D curved edges are physically visible against the
        // true-black root (the previous dark values washed out and the clay read flat).
        // Light mode keeps its compact bevel, guarded against thick painted borders.
        return Recipe(
            dropDp = depth * (if (lift) 1.2f else 1f) * (1f - pressure * .75f),
            featherDp = depth * 2.6f + 3f,
            bevelDp = if (dark) 2.6f else 1.25f,
            highlight = if (dark) .30f else if (action) .08f else .22f,
            shade = if (dark) .38f else if (action) .14f else if (level == 2) .22f else .065f,
            pressure = pressure
        )
    }
}

/** Explicit per-card subtones, not random colours tied to scroll position. */
enum class ClaySubtone { LAVENDER, PERIWINKLE, BLUSH }
