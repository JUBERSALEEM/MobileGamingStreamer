package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
    // Dark recesses use their near-black fill instead of being mixed back toward
    // the raised card, making the selected pill stand out inside the well.
    val body = if (inset && !action && !palette.isDark) mixColor(palette.surface, fill, .18f) else fill
    val upper = mixColor(body, light, if (!palette.isDark && !action) .76f else recipe.highlight)
    val lower = clayLowerTone(palette, body, action, rank, recipe.shade)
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
    // A compact, rounded extrusion behind the body gives cards and controls a
    // physical lower wall. It is draw-only: touch targets and layout stay intact.
    if (palette.isDark && drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = 1.dp, spread = 0.dp,
        color = Color(0xFF07080A),
        offset = DpOffset(0.dp, ClayEngineSpec.darkExtrusionDp(level, recipe.pressure).dp)))
    // Clay is a cushion lit from above, not a diagonal Glass-like colour wash.
    val tones = listOf(
        if (inset) mixColor(body, shadow, .025f) else upper,
        body,
        if (inset) mixColor(body, light, .08f) else lower
    )
    val bodyBrush = if (gradient == MgsGradient.DIAGONAL) Brush.verticalGradient(tones) else gradient.brush(tones)
    result = result.background(bodyBrush, shape)
    // The subtle contour and dot texture belongs only to neutral raised cards,
    // never text, colored actions, recessed wells, or tiny controls.
    if (palette.isDark && !inset && !action && rank == ClayRank.Card) {
        result = result.matteClayTexture(shape)
    }
    if (inset) {
        result = result.innerShadow(shape, Shadow(radius = 9.dp, spread = 0.dp,
            color = shadow.copy(alpha = if (palette.isDark) .62f else .16f), offset = DpOffset(2.dp, 3.dp)))
            .innerShadow(shape, Shadow(radius = 9.dp, spread = 0.dp,
                color = light.copy(alpha = if (palette.isDark) .18f else .64f), offset = DpOffset((-2).dp, (-3).dp)))
    } else {
        // One broad shoulder follows every edge/corner. Its opposing light lobes
        // blend into the body instead of stacking narrow ledges around the plate.
        val shoulder = recipe.bevelDp * when (rank) {
            ClayRank.Chip -> 4f
            ClayRank.Control -> 6f
            ClayRank.Card -> 8f
        } * (1f - recipe.pressure * .55f)
        result = result.innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
            color = light.copy(alpha = if (palette.isDark) .26f else if (action) .35f else .82f),
            offset = DpOffset((shoulder * .42f).dp, (shoulder * .48f).dp)))
            .innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
            color = shadow.copy(alpha = if (palette.isDark) .44f else .26f),
            offset = DpOffset((-shoulder * .38f).dp, (-shoulder * .48f).dp)))
            .innerShadow(shape, Shadow(radius = (recipe.bevelDp * 2f).dp, spread = 0.dp,
                color = light.copy(alpha = if (palette.isDark) .18f else if (action) .22f else .42f),
                offset = DpOffset(0.dp, 0.dp)))
    }
    return result
}

/** Cached, shape-clipped ribs and microdots, drawn behind content as in the matte reference. */
private fun Modifier.matteClayTexture(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val clip = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val ribs = Path().apply {
        val step = 28.dp.toPx()
        var x = -size.height
        while (x < size.width + step) {
            moveTo(x, size.height)
            cubicTo(x + size.height * .35f, size.height * .55f,
                x + size.height * .65f, size.height * .35f, x + size.height, 0f)
            x += step
        }
    }
    val spacing = 14.dp.toPx()
    val radius = 1.1.dp.toPx()
    val dots = Path().apply {
        var y = spacing * .5f
        while (y < size.height) {
            var x = spacing * .5f
            while (x < size.width) {
                addOval(Rect(x - radius, y - radius, x + radius, y + radius))
                x += spacing
            }
            y += spacing
        }
    }
    val lineWidth = 1.dp.toPx()
    val pattern = Color(0x0EFFFFFF)
    onDrawBehind {
        clipPath(clip) {
            drawPath(ribs, color = pattern, style = Stroke(width = lineWidth, cap = StrokeCap.Round))
            drawPath(dots, color = pattern)
        }
    }
}

// Neutral dark plates shade toward black rather than the accent, so stronger
// relief cannot wash the matte black surfaces with lavender.
internal fun clayLowerTone(palette: MgsPalette, body: Color, action: Boolean, rank: ClayRank, shade: Float): Color {
    val target = if (palette.isDark && !action) Color.Black else if (action) palette.primaryDeep else palette.primary
    val amount = if (!palette.isDark && !action) { if (rank == ClayRank.Card) .40f else .15f } else shade
    return mixColor(body, target, amount)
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
