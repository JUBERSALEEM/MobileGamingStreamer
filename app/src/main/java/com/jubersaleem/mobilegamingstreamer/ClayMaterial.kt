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
    state: MgsSurfaceState = MgsSurfaceState.REST
): Modifier {
    val style = LocalMgsStyle.current
    // Pigment affects neutral plates only. Keep semantic buttons/status colours and
    // their contrast pairs intact, and leave dark-mode legibility unchanged.
    val neutral = fill == palette.surface || fill == palette.elevated || fill == palette.inset ||
        fill == palette.surfaceDeep
    val plateFill = if (neutral && !palette.isDark)
        mixColor(fill, palette.primarySoft, style.plateRichness * .48f) else fill
    val surface = when (palette.material) {
        MgsMaterial.CLAY -> clayStudioMaterial(palette, shape, plateFill, relief, rank, state, drop, lift, style.gradient)
        MgsMaterial.GLASS -> glassMaterial(palette, shape, plateFill, relief, rank, rim, state, neutral)
        MgsMaterial.HYBRID -> glassMaterial(palette, shape, plateFill, relief, rank, rim, state, neutral)
        MgsMaterial.NEUMORPHISM -> neumorphicMaterial(
            palette, shape, plateFill, relief, rank, lift, drop, rim, state, style.neuExtrude, style.gradient, neutral
        )
    }
    return surface.mgsFocusRing(palette, shape, state)
}
