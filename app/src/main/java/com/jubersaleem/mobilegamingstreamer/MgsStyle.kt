package com.jubersaleem.mobilegamingstreamer

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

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
    TACTICAL_GRID("Tactical Grid", spotRadiusScale = 1f, spots = true, grid = true),
    CONTOUR_SILK("Contour Silk", spotRadiusScale = 1f, spots = true, grid = false),
    PRISM_BLOOM("Prism Bloom", spotRadiusScale = 1f, spots = true, grid = false);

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
    val plateRichness: Float = .5f,
    val gradient: MgsGradient = MgsGradient.DIAGONAL,
    val neuExtrude: Float = 1f
) {
    /** Clamps every value into its supported range. Non-finite values reset to the default. */
    fun clamped(): MgsStyleSettings = MgsStyleSettings(
        wallpaper = wallpaper,
        gradient = gradient,
        plateRichness = finiteOr(plateRichness, .5f).coerceIn(0f, 1f),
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

/** Logical directions use bounds at draw time, including tall pages and small pills. */
enum class MgsGradient(val label: String) {
    DIAGONAL("Diagonal"), HORIZONTAL("Left to right"), VERTICAL("Top to bottom"),
    REVERSE_HORIZONTAL("Right to left"), REVERSE_VERTICAL("Bottom to top");

    fun brush(colors: List<Color>): Brush =
        when (this) {
            HORIZONTAL -> Brush.horizontalGradient(colors)
            VERTICAL -> Brush.verticalGradient(colors)
            REVERSE_HORIZONTAL -> Brush.horizontalGradient(colors.reversed())
            REVERSE_VERTICAL -> Brush.verticalGradient(colors.reversed())
            DIAGONAL -> Brush.linearGradient(colors)
        }

    /**
     * A balanced two-tone gradient: each colour owns about 42% of the length,
     * with a short, symmetric 16% blend centred on the midpoint. This keeps the
     * two regions distinct without a hard seam and is shared by page fields,
     * selected surfaces and primary actions.
     */
    fun balancedBrush(first: Color, second: Color): Brush {
        val stops = balancedColorStops(first, second)
        return when (this) {
            HORIZONTAL, REVERSE_HORIZONTAL -> Brush.horizontalGradient(*stops)
            VERTICAL, REVERSE_VERTICAL -> Brush.verticalGradient(*stops)
            DIAGONAL -> Brush.linearGradient(*stops)
        }
    }

    /** Exposed internally so the exact 50/50 treatment can be regression-tested. */
    internal fun balancedColorStops(first: Color, second: Color): Array<Pair<Float, Color>> =
        if (this == REVERSE_HORIZONTAL || this == REVERSE_VERTICAL) {
            arrayOf(
                0f to second,
                BALANCED_START to second,
                BALANCED_END to first,
                1f to first
            )
        } else {
            arrayOf(
                0f to first,
                BALANCED_START to first,
                BALANCED_END to second,
                1f to second
            )
        }

    companion object {
        const val BALANCED_START = 0.42f
        const val BALANCED_END = 0.58f
    }
}
