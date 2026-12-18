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

/** Tone-on-tone Neu: two diffuse opposing casts; only explicit wells are carved. No painted outline. */
fun Modifier.neumorphicMaterial(
    palette: MgsPalette, shape: Shape, fill: Color, relief: ClayRelief,
    rank: ClayRank, lift: Boolean, drop: Boolean, rim: Boolean,
    state: MgsSurfaceState, extrude: Float = 1f, gradient: MgsGradient = MgsGradient.DIAGONAL, neutralFill: Boolean? = null
): Modifier {
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val recipe = NeuEngineSpec.resolve(level, palette.isDark, relief == ClayRelief.Concave,
        state.selected, state.pressed, extrude, lift)
    val neutral = neutralFill ?: (fill == palette.surface || fill == palette.elevated || fill == palette.inset ||
        fill == palette.surfaceDeep || fill == palette.background || fill == palette.backgroundDeep)
    val well = relief == ClayRelief.Concave
    val body = when {
        !neutral -> fill
        state.selected -> palette.primarySoft
        well -> palette.inset
        fill == palette.elevated -> palette.elevated
        else -> fill
    }
    val semanticDeep = when (fill) {
        palette.danger -> palette.dangerDeep
        palette.success -> palette.successDeep
        palette.warning -> palette.warningDeep
        palette.accent -> palette.accentDeep
        palette.secondary -> palette.secondaryDeep
        else -> null
    }
    val light = if (palette.isDark) palette.highlight else Color.White
    val shade = palette.clayShadow
    var result = this
    if (drop && recipe.depth < 1f) {
        val strength = 1f - recipe.depth
        result = result.dropShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
            color = light.copy(alpha = recipe.lightAlpha * strength),
            offset = DpOffset(-recipe.offsetDp.dp, -recipe.offsetDp.dp)))
            .dropShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
                color = shade.copy(alpha = recipe.shadeAlpha * strength),
                offset = DpOffset(recipe.offsetDp.dp, recipe.offsetDp.dp)))
    }
    // Reference plates are almost white on the lit side, ice-blue below. Wells reverse
    // the gradient; saturated action buttons keep their pigment instead of turning pastel.
    val top = when {
        well -> mixColor(body, shade, if (palette.isDark) .08f else .11f)
        neutral -> mixColor(body, light, if (palette.isDark) .025f else .34f)
        else -> mixColor(body, light, .04f)
    }
    val bottom = if (well) mixColor(body, light, if (palette.isDark) .025f else .24f)
        else if (neutral) mixColor(body, palette.surfaceDeep, if (state.selected) .20f else .44f)
        else mixColor(body, semanticDeep ?: palette.safePrimaryGradientEnd(), .20f)
    val faceBrush = if (!well && (!neutral || state.selected)) {
        gradient.balancedBrush(top, bottom)
    } else {
        gradient.brush(listOf(top, body, bottom))
    }
    result = result.background(faceBrush, shape)
    // A diffuse inner lip, not a stroked perimeter or a thick corner border.
    if (rim && !well && neutral && recipe.depth < 1f) result = result.innerShadow(shape,
        Shadow(radius = 2.dp, spread = 0.dp,
            color = light.copy(alpha = (if (palette.isDark) .08f else .80f) * (1f - recipe.depth)),
            offset = DpOffset(1.dp, 1.dp)))
    if (recipe.depth > 0f) result = result
        .innerShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
            color = shade.copy(alpha = recipe.shadeAlpha * recipe.depth),
            offset = DpOffset(recipe.offsetDp.dp, recipe.offsetDp.dp)))
        .innerShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
            color = light.copy(alpha = recipe.lightAlpha * recipe.depth),
            offset = DpOffset(-recipe.offsetDp.dp, -recipe.offsetDp.dp)))
    return result
}
