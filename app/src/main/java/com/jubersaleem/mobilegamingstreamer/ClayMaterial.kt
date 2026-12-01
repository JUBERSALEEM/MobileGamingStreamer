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

/** Shared material entry point. New cached optical skins draw in onDrawBehind,
 * below all content. Glass retains its ambient-backdrop blur; every engine uses
 * the supplied CSS's own dome/contour treatment. Focus remains above the skin.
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
        MgsMaterial.CLAY -> studioSurface(palette, shape, fill, relief, rank, state, drop, lift)
        MgsMaterial.GLASS -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
            .studioSurface(palette, shape, fill, relief, rank, state, drop, lift)
        MgsMaterial.HYBRID -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
            .studioSurface(palette, shape, fill, relief, rank, state, drop, lift)
        MgsMaterial.NEUMORPHISM -> neumorphicMaterial(
            palette, shape, fill, relief, rank, lift, drop, rim, state, style.neuExtrude
        )
    }
    return surface.mgsFocusRing(palette, shape, state)
}
