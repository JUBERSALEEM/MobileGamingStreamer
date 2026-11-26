package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/**
 * Surface material for every card, section, icon tile and button.
 *
 * CLAY is the original ProGlass look and stays the default. GLASS is a frosted,
 * translucent surface over an ambient backdrop, with backdrop blur on API 31+.
 * NEUMORPHISM is one tone with soft opposing shadows and inset wells.
 *
 * Pure Kotlin tokens only (no Android types), so the parameters are unit-tested
 * on the JVM. The drawing lives in ClayMaterial.kt, GlassMaterial.kt and
 * NeuMaterial.kt.
 */
enum class MgsMaterial { CLAY, GLASS, NEUMORPHISM }

/** Which colour of the palette a glass ambient spot uses. */
enum class GlassSpotRole { PRIMARY, ACCENT, SECONDARY }

/** One soft colour spot on the glass ambient backdrop. Positions are fractions of the canvas. */
data class GlassSpot(val fx: Float, val fy: Float, val radiusFrac: Float, val role: GlassSpotRole)

/**
 * Glass parameters. Sources and rationale are in docs/THEME_ENGINE.md.
 *
 * Fill opacity and spot opacity trade blur visibility against text contrast.
 * They are pinned by GlassContrastTest.
 */
object GlassTokens {
    /** Backdrop blur radius in dp. Applied on API 31+ only (RenderEffect). */
    const val BLUR_DP = 18f

    /**
     * Fill opacity by rank, per base. Lower values let more of the backdrop through.
     * Pinned by GlassContrastTest: body text and status inks reach 4.5:1 over every
     * surface, including over the strongest ambient spot.
     */
    fun fillAlpha(rank: ClayRank, isDark: Boolean): Float = when (rank) {
        ClayRank.Card -> 0.66f
        ClayRank.Control -> if (isDark) 0.76f else 0.78f
        ClayRank.Chip -> 0.84f
    }

    /**
     * White sheen over the top of a glass surface. Light mode only. In dark mode a
     * sheen lifts the fill enough to lower light text below 4.5:1 (GlassContrastTest),
     * so dark glass uses the rim and edge highlight instead.
     */
    fun sheenAlpha(isDark: Boolean): Float = if (isDark) 0f else 0.30f

    /** Accent tint on a selected glass surface. Light mode only, for the same contrast reason. */
    fun selectedTintAlpha(isDark: Boolean): Float = if (isDark) 0f else 0.10f

    /** Sheen is dimmed while pressed, so a pressed glass surface reads as pushed in. */
    fun pressedSheenScale(pressed: Float): Float = 1f - 0.5f * pressed.coerceIn(0f, 1f)

    /** Opacity of the gradient rim (top-left highlight fading to the edge tone). */
    fun rimAlpha(isDark: Boolean): Float = if (isDark) 0.42f else 0.9f

    /** Opacity of the colour spots on the ambient backdrop. */
    fun spotAlpha(isDark: Boolean): Float = if (isDark) 0.22f else 0.12f

    /** Fill opacity for inset wells. Wells hold status text, so they are more opaque than cards. */
    const val WELL_ALPHA = 0.92f

    /** Ambient spots, drawn in window coordinates so cards can sample the same field. */
    val SPOTS: List<GlassSpot> = listOf(
        GlassSpot(fx = 0.12f, fy = 0.10f, radiusFrac = 0.55f, role = GlassSpotRole.PRIMARY),
        GlassSpot(fx = 0.92f, fy = 0.40f, radiusFrac = 0.50f, role = GlassSpotRole.ACCENT),
        GlassSpot(fx = 0.30f, fy = 0.92f, radiusFrac = 0.60f, role = GlassSpotRole.SECONDARY)
    )

    /** Linear blend of [top] over [under] at [alpha] (opaque result). */
    fun composite(top: Color, alpha: Float, under: Color): Color = Color(
        red = top.red * alpha + under.red * (1f - alpha),
        green = top.green * alpha + under.green * (1f - alpha),
        blue = top.blue * alpha + under.blue * (1f - alpha),
        alpha = 1f
    )
}

/**
 * Neumorphism parameters. The light shadow is up-left, the dark shadow is
 * down-right. Inset wells use the same two shadows drawn inside the shape.
 */
object NeuTokens {
    /** Opacity of the light (highlight) shadow. */
    const val LIGHT_ALPHA = 0.9f

    /** Opacity of the dark (shade) shadow. Dark mode needs more to read. */
    fun shadeAlpha(isDark: Boolean): Float = if (isDark) 0.7f else 0.6f

    /** Offset of each shadow in dp, by rank. Lift is the deepest. */
    fun offsetDp(rank: ClayRank, lift: Boolean): Float = when {
        lift -> 11f
        rank == ClayRank.Card -> 7f
        rank == ClayRank.Control -> 4f
        else -> 2.5f
    }

    /** Blur of each shadow in dp, by rank. */
    fun blurDp(rank: ClayRank, lift: Boolean): Float = when {
        lift -> 20f
        rank == ClayRank.Card -> 14f
        rank == ClayRank.Control -> 8f
        else -> 4f
    }

    /**
     * Hybrid border on a neumorphic surface (research: shadow-only edges fail
     * non-text contrast). Stronger in dark mode, where the shade is subtle.
     */
    fun hybridBorderAlpha(isDark: Boolean): Float = if (isDark) 0.30f else 0.22f

    /** Offset and blur of an inset (pressed or field) well, in dp. */
    const val INSET_OFFSET_DP = 3f
    const val INSET_BLUR_DP = 6f
}

/**
 * Applies a material to a palette. Clay keeps the palette unchanged. Glass keeps
 * the palette colours (its translucency comes from [GlassTokens]). Neumorphism
 * uses a single tone, so every surface equals the background and the shadows do
 * the work.
 */
fun MgsPalette.withMaterial(material: MgsMaterial): MgsPalette = when (material) {
    MgsMaterial.CLAY -> copy(material = MgsMaterial.CLAY)
    MgsMaterial.GLASS -> copy(material = MgsMaterial.GLASS)
    MgsMaterial.NEUMORPHISM -> copy(
        material = MgsMaterial.NEUMORPHISM,
        surface = background,
        elevated = background,
        inset = background
    )
}
