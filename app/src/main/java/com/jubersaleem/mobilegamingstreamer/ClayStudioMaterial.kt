package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/** Rounded opaque clay volume. Real blurred masks, never nested solid silhouette strokes. */
internal fun Modifier.clayStudioMaterial(
    palette: MgsPalette, shape: Shape, fill: Color, relief: ClayRelief,
    rank: ClayRank, state: MgsSurfaceState, drop: Boolean, lift: Boolean, gradient: MgsGradient = MgsGradient.DIAGONAL
): Modifier {
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val inset = relief == ClayRelief.Concave
    val action = fill == palette.primary || fill == palette.primaryDeep || fill == palette.danger || fill == palette.success
    val recipe = ClayEngineSpec.resolve(level, palette.isDark, action, inset, state.pressed, lift)
    val light = if (palette.isDark) palette.highlight else Color.White
    val shadow = if (palette.isDark) Color.Black else mixColor(palette.clayShadow, palette.text, .12f)
    val body = if (inset && !action) mixColor(palette.surface, fill, .18f) else fill
    val upper = mixColor(body, light, if (!palette.isDark && !action) .76f else recipe.highlight)
    val lower = mixColor(body, if (action) palette.primaryDeep else palette.primary,
        if (!palette.isDark && !action) { if (rank == ClayRank.Card) .40f else .15f } else recipe.shade)
    var result = this
    // Shadows belong outside the outline. No spread means no coloured border around corners.
    if (drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = (recipe.featherDp + if (!palette.isDark && rank == ClayRank.Card) 3f else 1f).dp, spread = 0.dp,
        color = shadow.copy(alpha = if (palette.isDark) .32f else .24f),
        offset = DpOffset(0.dp, (recipe.dropDp + if (rank == ClayRank.Card) 2f else 1f).dp)))
    // A close contact shadow anchors the inflated body independently of its soft cast shadow.
    if (drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = (recipe.dropDp * .65f + 1f).dp, spread = 0.dp,
        color = shadow.copy(alpha = if (palette.isDark) .22f else .14f),
        offset = DpOffset(0.dp, (recipe.dropDp * .6f).dp)))
    // Clay is a cushion lit from above, not a diagonal Glass-like colour wash.
    val tones = listOf(
        if (inset) mixColor(body, shadow, .025f) else upper,
        body,
        if (inset) mixColor(body, light, .08f) else lower
    )
    val bodyBrush = if (gradient == MgsGradient.DIAGONAL) Brush.verticalGradient(tones) else gradient.brush(tones)
    result = result.background(bodyBrush, shape)
    if (inset) {
        result = result.innerShadow(shape, Shadow(radius = 9.dp, spread = 0.dp,
            color = shadow.copy(alpha = if (palette.isDark) .28f else .16f), offset = DpOffset(2.dp, 3.dp)))
            .innerShadow(shape, Shadow(radius = 9.dp, spread = 0.dp,
                color = light.copy(alpha = if (palette.isDark) .07f else .64f), offset = DpOffset((-2).dp, (-3).dp)))
    } else {
        // A blurred, zero-offset mask rolls around the COMPLETE outline, including
        // vertical sides and corners. Directional lobes then give that roll volume.
        // Spread stays zero: this is a curved shoulder, never a solid painted border.
        val shoulder = recipe.bevelDp * when (rank) {
            ClayRank.Chip -> 3f
            ClayRank.Control -> 4f
            ClayRank.Card -> 6f
        } * (1f - recipe.pressure * .55f)
        result = result.innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
            color = shadow.copy(alpha = if (palette.isDark) .20f else .14f),
            offset = DpOffset(0.dp, 0.dp)))
            .innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
                color = light.copy(alpha = if (palette.isDark) .09f else if (action) .22f else .58f),
                offset = DpOffset((shoulder * .45f).dp, (shoulder * .55f).dp)))
            .innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
                color = shadow.copy(alpha = if (palette.isDark) .26f else .24f),
                offset = DpOffset((-shoulder * .35f).dp, (-shoulder * .55f).dp)))
            .innerShadow(shape, Shadow(radius = (recipe.bevelDp * 2f).dp, spread = 0.dp,
            color = light.copy(alpha = if (palette.isDark) .12f else if (action) .42f else .90f),
            offset = DpOffset(1.dp, 1.dp)))
            .innerShadow(shape, Shadow(radius = (recipe.bevelDp * 3f).dp, spread = 0.dp,
                color = shadow.copy(alpha = if (palette.isDark) .18f else .22f),
                offset = DpOffset((-1).dp, (-3).dp)))
    }
    return result
}

internal fun claySubtoneFill(palette: MgsPalette, subtone: ClaySubtone): Color {
    if (palette.material != MgsMaterial.CLAY || palette.isDark) return palette.surface
    val tint = Color(when (subtone) {
        ClaySubtone.LAVENDER -> ClayEngineSpec.LILAC_ARGB
        ClaySubtone.PERIWINKLE -> ClayEngineSpec.PERIWINKLE_ARGB
        ClaySubtone.BLUSH -> ClayEngineSpec.BLUSH_ARGB
    })
    // The chosen palette remains authoritative; subtones should not repaint Rose as lavender.
    return mixColor(palette.surface, tint, .48f)
}
