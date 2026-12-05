package com.jubersaleem.mobilegamingstreamer

/**
 * Compile bridge for the local JVM harness. MgsMaterialTokens.kt,
 * MgsStyle.kt and StudioPalettes.kt are census-excluded (androidx.compose
 * imports), but pure main code (ThemePrefs) and their pure tests still
 * need these types. Members mirror the release sources at bridge-creation
 * time; these files are NOT compiler cross-checked against the real ones
 * (the real files never compile here), so a behavioural change in the real
 * source must be mirrored by hand. Pure tests that exercise the shared
 * behaviour (MgsStyleSettingsTest, StudioPickerTest, ThemePrefsTest) are
 * the drift check: they run against BOTH the real types under Gradle/CI
 * and these bridges in the harness.
 */

object GlassTokens {
    /** Backdrop blur radius in dp. Applied on API 31+ only (RenderEffect). */
    const val BLUR_DP = 18f
}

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

enum class MgsGradient { DIAGONAL, HORIZONTAL, VERTICAL, REVERSE_HORIZONTAL, REVERSE_VERTICAL }

data class MgsStyleSettings(
    val wallpaper: MgsWallpaper = MgsWallpaper.AMBIENT,
    /** Backdrop blur radius for glass and hybrid, in dp. 0 turns the blur off. */
    val frostBlurDp: Float = GlassTokens.BLUR_DP,
    val plateRichness: Float = .5f,
    val gradient: MgsGradient = MgsGradient.DIAGONAL,
    /** Scale of the neumorphic shadow offset and blur. 1 is the shipped depth. */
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

enum class StudioPalette(val label: String) {
    MATTE_BLACK("Matte Black"),
    DEFAULT("Lavender Clay"),
    SLATE("Sky Blue"),
    PASTEL("Periwinkle"),
    EMERALD("Mint Frost"),
    CORAL("Peach Glow"),
    OBSIDIAN("Rose Quartz"),
    AMBER("Amber Clay"),
    IRIS("Iris Clay");

    companion object {
        /** The choice with this picker label. An unknown label falls back to DEFAULT. */
        fun fromLabel(label: String): StudioPalette =
            values().firstOrNull { it.label == label } ?: DEFAULT
    }
}
