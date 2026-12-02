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
    val surface = when (palette.material) {
        MgsMaterial.CLAY -> clayStudioMaterial(palette, shape, fill, relief, rank, state, drop, lift)
        MgsMaterial.GLASS -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
        MgsMaterial.HYBRID -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
        MgsMaterial.NEUMORPHISM -> neumorphicMaterial(
            palette, shape, fill, relief, rank, lift, drop, rim, state, style.neuExtrude
        )
    }
    return surface.mgsFocusRing(palette, shape, state)
}
