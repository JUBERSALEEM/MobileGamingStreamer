package com.jubersaleem.mobilegamingstreamer

import androidx.compose.runtime.compositionLocalOf

/**
 * The scene behind the surfaces. AMBIENT is the shipped look and the default.
 *
 * Glass and hybrid surfaces blur whatever the scene paints behind them, so the spots
 * decide what they frost. The grid is a decorative line pattern and is drawn for every
 * surface style, including clay.
 */
enum class MgsWallpaper(
    val label: String,
    /** Radius of each ambient spot, as a multiple of the shipped radius. */
    val spotRadiusScale: Float,
    /** Draw the ambient spots (blurred by glass and hybrid). */
    val spots: Boolean,
    /** Draw a faint grid over the scene. */
    val grid: Boolean
) {
    AMBIENT("Ambient", spotRadiusScale = 1f, spots = true, grid = false),
    AURORA("Aurora Mesh", spotRadiusScale = 1.6f, spots = true, grid = false),
    SOFT_MATTE("Soft Matte", spotRadiusScale = 1f, spots = false, grid = false),
    TACTICAL_GRID("Tactical Grid", spotRadiusScale = 1f, spots = true, grid = true);

    companion object {
        /** Wallpaper choices in picker order. */
        fun labels(): List<String> = values().map { it.label }

        /** The wallpaper with this picker label. An unknown label falls back to AMBIENT. */
        fun fromLabel(label: String): MgsWallpaper =
            values().firstOrNull { it.label == label } ?: AMBIENT
    }
}

/**
 * Global surface-style settings chosen on the Appearance page. Defaults are the shipped
 * look, so nothing changes until a control is moved. Glass fill is not a setting: it is
 * defined by GlassEngineSpec rather than a user-adjustable percentage.
 */
data class MgsStyleSettings(
    val wallpaper: MgsWallpaper = MgsWallpaper.AMBIENT,
    /** Backdrop blur radius for glass and hybrid, in dp. 0 turns the blur off. */
    val frostBlurDp: Float = GlassTokens.BLUR_DP,
    /** Scale of the neumorphic shadow offset and blur. 1 is the shipped depth. */
    val neuExtrude: Float = 1f
) {
    /** Clamps every value into its supported range. Non-finite values reset to the default. */
    fun clamped(): MgsStyleSettings = MgsStyleSettings(
        wallpaper = wallpaper,
        frostBlurDp = finiteOr(frostBlurDp, GlassTokens.BLUR_DP).coerceIn(FROST_MIN, FROST_MAX),
        neuExtrude = finiteOr(neuExtrude, 1f).coerceIn(EXTRUDE_MIN, EXTRUDE_MAX)
    )

    companion object {
        const val FROST_MIN = 0f
        const val FROST_MAX = 36f
        const val EXTRUDE_MIN = 0.5f
        const val EXTRUDE_MAX = 1.5f

        private fun finiteOr(value: Float, fallback: Float): Float =
            if (value.isFinite()) value else fallback
    }
}

/** The style settings in effect for this composition. Provided by [MgsTheme]. */
val LocalMgsStyle = compositionLocalOf { MgsStyleSettings() }
