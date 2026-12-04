package com.jubersaleem.mobilegamingstreamer

/** Platform-independent Neu geometry, separate from Glass optics and Clay cushions. */
internal object NeuEngineSpec {
    data class Recipe(
        val offsetDp: Float,
        val featherDp: Float,
        val insetDp: Float,
        val lightAlpha: Float,
        val shadeAlpha: Float,
        val depth: Float
    )

    fun resolve(level: Int, dark: Boolean, inset: Boolean, selected: Boolean,
        pressed: Float, extrusion: Float, lift: Boolean): Recipe {
        val scale = extrusion.takeIf { it.isFinite() }?.coerceIn(0f, 2f) ?: 1f
        val pressure = pressed.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val offset = when (level.coerceIn(0, 2)) { 0 -> 2f; 1 -> 4f; else -> 5f }
        return Recipe(
            offsetDp = offset * scale * if (lift) 1.15f else 1f,
            featherDp = offset * 2.4f * scale,
            insetDp = 1.5f * scale,
            lightAlpha = if (dark) .10f else .94f,
            shadeAlpha = if (dark) .45f else .32f,
            depth = if (inset) 1f else pressure
        )
    }
}
