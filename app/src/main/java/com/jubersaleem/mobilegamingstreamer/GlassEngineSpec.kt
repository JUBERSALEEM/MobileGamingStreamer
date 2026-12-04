package com.jubersaleem.mobilegamingstreamer

/** Platform-independent optical rules. No Android, Compose, blur API or Clay/Neu
 * types: a different platform can implement the same recipe with its own renderer.
 * This is a glassmorphic design engine, not Apple's proprietary Liquid Glass.
 */
internal object GlassEngineSpec {
    const val LIGHT_PINK_ARGB: Long = 0xFFE838F5
    const val LIGHT_CYAN_ARGB: Long = 0xFF00CBEA
    const val LIGHT_VIOLET_ARGB: Long = 0xFF7548F0
    const val ACTION_BLUE_ARGB: Long = 0xFF3854D9
    const val RIM_DP = .9f
    const val SELECTED_RIM_DP = 1.2f
    const val SHEEN_EXTENT = .55f
    const val SPECULAR_X = .20f
    const val SPECULAR_RADIUS = .60f

    const val EDGE_REFRACTION_SCALE = 1.055f
    fun edgeBandDp(level: Int): Float = when (level.coerceIn(0, 2)) {
        0 -> 2f
        1 -> 3.5f
        else -> 6f
    }

    data class OpticalRecipe(
        val fillAlpha: Float,
        val sheenAlpha: Float,
        val rimAlpha: Float,
        val colourTransmission: Float,
        val selectionAlpha: Float,
        val plateAlpha: Float
    )

    fun resolve(dark: Boolean, action: Boolean, inset: Boolean, pressed: Float, hybrid: Boolean, level: Int = 2): OpticalRecipe {
        val pressure = pressed.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        return OpticalRecipe(
            fillAlpha = when {
                action -> .94f // Saturated primary controls keep their own readable ink pair.
                hybrid -> if (dark) .24f else .16f
                inset -> if (dark) .16f else .10f
                else -> if (dark) .12f else .07f
            },
            sheenAlpha = (if (dark) .02f else .10f) * (1f - .5f * pressure),
            rimAlpha = if (dark) .42f else .90f,
            colourTransmission = if (action) 0f else if (dark) .025f else .04f,
            selectionAlpha = if (dark) .04f else .035f,
            plateAlpha = if (action) 0f else when {
                dark -> if (inset) .025f else .035f
                inset -> .05f
                level <= 0 -> .035f
                level == 1 -> .05f
                else -> .07f
            }
        )
    }
}
