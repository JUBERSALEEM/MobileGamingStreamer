package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/** Compatibility entry for older Clay call sites. No multi-engine optics live
 * here: Glass, Clay and Neu each own their renderer and platform-neutral recipe.
 */
internal fun Modifier.studioSurface(
    palette: MgsPalette, shape: Shape, fill: Color, relief: ClayRelief,
    rank: ClayRank, state: MgsSurfaceState, drop: Boolean = true,
    lift: Boolean = false, extrusion: Float = 1f
): Modifier = clayStudioMaterial(palette, shape, fill, relief, rank, state, drop, lift)
