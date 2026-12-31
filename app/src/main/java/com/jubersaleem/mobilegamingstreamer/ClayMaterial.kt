package com.jubersaleem.mobilegamingstreamer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/** Convex: a raised, inflated lump. Concave: a pressed well (ProGlass Relief.Inset). */
enum class ClayRelief { Convex, Concave }

/**
 * ProGlass ClayRank. Chip and Control use the control shadows and a compact bevel.
 * Card uses the card shadows and the full bevel.
 */
enum class ClayRank { Chip, Control, Card }

/** Shared routing only. Each engine paints in onDrawBehind below sharp content.
 * Glass, Clay and Neu own separate renderers. Focus stays above every material.
 */
@Composable
fun Modifier.clayMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief = ClayRelief.Convex,
    rank: ClayRank = ClayRank.Card,
    lift: Boolean = false,
    drop: Boolean = true,
    rim: Boolean = true,
    state: MgsSurfaceState = MgsSurfaceState.REST,
    neutralFill: Boolean? = null,
    /** Per-card multi-colour pastel/jewel clay pigment (CLAY material only). */
    pigment: ClayPigment? = null
): Modifier {
    val style = LocalMgsStyle.current
    // Keep neutral cards luminous and coordinated in light mode while preserving
    // semantic action/status pigments. Selection adds a stronger theme tint; dark
    // surfaces use a restrained palette tint instead of being washed toward white.
    val neutral = neutralFill ?: (fill == palette.surface || fill == palette.elevated || fill == palette.inset ||
        fill == palette.surfaceDeep)
    val plateFill = when {
        neutral && !palette.isDark -> {
            val pigment = style.plateRichness * if (state.selected) .66f else .34f
            val toned = mixColor(fill, palette.primarySoft, pigment)
            if (rank == ClayRank.Card && relief == ClayRelief.Convex) mixColor(toned, Color.White, .06f) else toned
        }
        neutral && palette.isDark && state.selected && palette.material == MgsMaterial.CLAY ->
            mixColor(fill, palette.primarySoft, .46f)
        // Dark clay used to be strictly monochrome; a restrained wash of the
        // active palette's own soft accent makes every screen colourful without
        // changing the contrast-tested palette tokens or lifting card luminance.
        neutral && palette.isDark && palette.material == MgsMaterial.CLAY ->
            mixColor(fill, palette.primarySoft, style.plateRichness * .18f)
        else -> fill
    }
    val surface = when (palette.material) {
        MgsMaterial.CLAY -> clayStudioMaterial(
            palette, shape, plateFill, relief, rank, state, drop, lift, style.gradient, neutral, pigment
        )
        MgsMaterial.GLASS -> glassMaterial(palette, shape, plateFill, relief, rank, rim, state, neutral)
        MgsMaterial.HYBRID -> glassMaterial(palette, shape, plateFill, relief, rank, rim, state, neutral)
        MgsMaterial.NEUMORPHISM -> neumorphicMaterial(
            palette, shape, plateFill, relief, rank, lift, drop, rim, state, style.neuExtrude, style.gradient, neutral
        )
    }
    return surface.mgsFocusRing(palette, shape, state)
}
