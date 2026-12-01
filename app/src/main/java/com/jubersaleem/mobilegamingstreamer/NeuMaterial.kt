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
    state: MgsSurfaceState, extrude: Float = 1f
): Modifier {
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val recipe = NeuEngineSpec.resolve(level, palette.isDark, relief == ClayRelief.Concave,
        state.selected, state.pressed, extrude, lift)
    val neutral = fill == palette.surface || fill == palette.elevated || fill == palette.inset ||
        fill == palette.surfaceDeep || fill == palette.background || fill == palette.backgroundDeep
    val body = if (neutral) palette.surface else fill
    val light = if (palette.isDark) palette.highlight else Color.White
    val shade = mixColor(palette.clayShadow, palette.text, if (palette.isDark) .05f else .14f)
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
    result = result.background(Brush.linearGradient(listOf(
        mixColor(body, light, if (palette.isDark) .018f else .035f), body,
        mixColor(body, shade, if (palette.isDark) .018f else .025f)
    )), shape)
    if (recipe.depth > 0f) result = result
        .innerShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
            color = shade.copy(alpha = recipe.shadeAlpha * recipe.depth),
            offset = DpOffset(recipe.offsetDp.dp, recipe.offsetDp.dp)))
        .innerShadow(shape, Shadow(radius = recipe.featherDp.dp, spread = 0.dp,
            color = light.copy(alpha = recipe.lightAlpha * recipe.depth),
            offset = DpOffset(-recipe.offsetDp.dp, -recipe.offsetDp.dp)))
    return result
}
