package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/**
 * Surface material for every card, section, icon tile and button.
 *
 * CLAY is the original ProGlass look and stays the default. GLASS is a fully clear
 * surface over an ambient backdrop: no fill, frosted by backdrop blur on API 31+,
 * defined by a sheen and a rim. Its ink is nudged for contrast (see GlassTokens).
 * NEUMORPHISM is one tone with soft opposing shadows and inset wells.
 *
 * Pure Kotlin tokens only (no Android types), so the parameters are unit-tested
 * on the JVM. The drawing lives in ClayMaterial.kt, GlassMaterial.kt and
 * NeuMaterial.kt.
 */
enum class MgsMaterial { CLAY, GLASS, NEUMORPHISM, HYBRID }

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
     * Fill opacity by rank. Glass is fully clear (0), as in iOS Liquid Glass: the
     * surface shows the ambient backdrop, and the blur, sheen and rim define it.
     * Legibility without a fill comes from [inked] on the ink colours. Pinned by
     * GlassContrastTest and MgsMaterialTokensTest.
     */
    fun fillAlpha(rank: ClayRank, isDark: Boolean): Float = 0f

    /**
     * Ink nudge for glass. Non-text inks move toward black on light and toward white
     * on dark, by this fraction, so they reach 4.5:1 on the clear backdrop. Text is
     * never nudged. Values come from the offline check in docs/THEME_ENGINE.md; the
     * minimum margins they give are 4.61:1 (light) and 4.64:1 (dark).
     */
    fun inkNudge(isDark: Boolean): Float = if (isDark) 0.20f else 0.06f

    /** [ink] moved toward the nudge target by [inkNudge]. Alpha is kept. */
    fun inked(ink: Color, isDark: Boolean): Color {
        val k = inkNudge(isDark)
        val target = if (isDark) 1f else 0f
        return Color(
            red = ink.red + (target - ink.red) * k,
            green = ink.green + (target - ink.green) * k,
            blue = ink.blue + (target - ink.blue) * k,
            alpha = ink.alpha
        )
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

    /** Fill opacity for inset wells. Zero, like every glass surface. */
    const val WELL_ALPHA = 0f

    /**
     * Fill opacity of a Hybrid surface: a blurred, mostly opaque layer over the
     * ambient field (Hybrid Clay-Glass). Checked by HybridMaterialTest. Glass stays clear.
     */
    const val HYBRID_FILL_ALPHA = 0.64f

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
 * The ambient surfaces a glass or hybrid surface can sit on: the root wash and each
 * colour spot, before any fill. Built the same way the drawing code builds them.
 */
internal fun ambientBackdrops(p: MgsPalette): List<Color> {
    val spotAlpha = GlassTokens.spotAlpha(p.isDark)
    val bases = listOf(p.background, p.surfaceDeep)
    val unders = mutableListOf<Color>()
    unders += bases
    for (base in bases) {
        for (spot in GlassTokens.SPOTS) {
            val tint = when (spot.role) {
                GlassSpotRole.PRIMARY -> p.primary
                GlassSpotRole.ACCENT -> p.accent
                GlassSpotRole.SECONDARY -> p.secondary
            }
            unders += mixColor(base, tint, spotAlpha)
        }
    }
    return unders
}

/**
 * The surfaces a Hybrid surface can sit on: the hybrid fill over each ambient
 * backdrop, with the light-mode sheen. Built the same way the drawing code builds
 * them, so the ink check and the screen agree.
 */
internal fun hybridBackdrops(p: MgsPalette): List<Color> {
    val sheen = GlassTokens.sheenAlpha(p.isDark)
    return ambientBackdrops(p).map { under ->
        val filled = mixColor(under, p.surface, GlassTokens.HYBRID_FILL_ALPHA)
        mixColor(filled, Color.White, sheen)
    }
}

/**
 * Applies a material to a palette. Clay keeps the palette unchanged. Glass keeps
 * the palette colours (its translucency comes from [GlassTokens]). Neumorphism
 * uses a single tone, so every surface equals the background and the shadows do
 * the work.
 */
fun MgsPalette.withMaterial(material: MgsMaterial): MgsPalette = when (material) {
    MgsMaterial.CLAY -> copy(material = MgsMaterial.CLAY)
    MgsMaterial.GLASS -> {
        // Surfaces and the primary and secondary base colours are unchanged. Ink
        // fields move by GlassTokens.inkNudge. The ambient spots read accent, so they
        // use the nudged accent too, which keeps the contrast check on one palette.
        fun ink(c: Color): Color = GlassTokens.inked(c, isDark)
        copy(
            material = MgsMaterial.GLASS,
            muted = ink(muted),
            disabled = ink(disabled),
            primaryInk = ink(primaryInk),
            secondaryInk = ink(secondaryInk),
            accent = ink(accent),
            accentDeep = ink(accentDeep),
            danger = ink(danger),
            dangerDeep = ink(dangerDeep),
            success = ink(success),
            successDeep = ink(successDeep),
            warning = ink(warning),
            warningDeep = ink(warningDeep)
        )
    }
    MgsMaterial.HYBRID -> {
        // The inks are checked against the 64% hybrid composites, so each one reaches
        // 4.5:1 on the surface it actually sits on. Text is not nudged.
        val backs = hybridBackdrops(this)
        fun ink(c: Color): Color = readableInk(c, text, backs)
        copy(
            material = MgsMaterial.HYBRID,
            muted = ink(muted),
            disabled = ink(disabled),
            primaryInk = ink(primaryInk),
            secondaryInk = ink(secondaryInk),
            accent = ink(accent),
            accentDeep = ink(accentDeep),
            danger = ink(danger),
            dangerDeep = ink(dangerDeep),
            success = ink(success),
            successDeep = ink(successDeep),
            warning = ink(warning),
            warningDeep = ink(warningDeep)
        )
    }
    MgsMaterial.NEUMORPHISM -> {
        // Continuous softly pigmented canvas, not white cards on a different page tone.
        val canvas = if (isDark) background else mixColor(background, surface, .68f)
        copy(material = MgsMaterial.NEUMORPHISM, background = canvas,
            backgroundDeep = canvas, surface = canvas, elevated = canvas, inset = canvas)
    }
}
