package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/** Paired light/dark extrusion and concave wells from the studio CSS specification. */
fun Modifier.neumorphicMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    lift: Boolean,
    drop: Boolean,
    rim: Boolean,
    state: MgsSurfaceState,
    extrude: Float = 1f
): Modifier = studioSurface(palette, shape, fill, relief, rank, state, drop, lift, extrude)
