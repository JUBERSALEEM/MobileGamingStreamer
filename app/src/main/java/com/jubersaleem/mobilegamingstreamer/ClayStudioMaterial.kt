package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/** Rounded opaque clay volume. Real blurred masks, never nested solid silhouette strokes. */
internal fun Modifier.clayStudioMaterial(
    palette: MgsPalette, shape: Shape, fill: Color, relief: ClayRelief,
    rank: ClayRank, state: MgsSurfaceState, drop: Boolean, lift: Boolean,
    gradient: MgsGradient = MgsGradient.DIAGONAL,
    neutral: Boolean = fill == palette.surface || fill == palette.elevated ||
        fill == palette.inset || fill == palette.surfaceDeep,
    /** Optional per-card multi-colour clay pigment; null keeps the neutral clay recipe. */
    pigment: ClayPigment? = null
): Modifier {
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val inset = relief == ClayRelief.Concave
    val semanticDeep = when (fill) {
        palette.danger -> palette.dangerDeep
        palette.success -> palette.successDeep
        palette.warning -> palette.warningDeep
        palette.accent -> palette.accentDeep
        palette.secondary -> palette.secondaryDeep
        else -> null
    }
    val action = fill == palette.primary || fill == palette.primaryDeep || semanticDeep != null
    val selectedNeutral = state.selected && neutral && !inset && !action
    val recipe = ClayEngineSpec.resolve(level, palette.isDark, action, inset, state.pressed, lift)
    val light = if (palette.isDark) palette.highlight else Color.White
    // Pigmented clay casts a shadow tinted by its own hue rather than flat black,
    // and shades its lower bevel toward that same pigment (the reference look).
    val pStops = if (palette.material == MgsMaterial.CLAY) pigment?.stops(palette) else null
    val shadow = if (pStops != null) pigment!!.shadow(palette)
        else if (palette.isDark) Color.Black else mixColor(palette.clayShadow, palette.text, .12f)
    // Dark recesses use their near-black fill instead of being mixed back toward
    // the raised card, making the selected pill stand out inside the well.
    val body = if (inset && !action && !palette.isDark) mixColor(palette.surface, fill, .18f) else fill
    val upper = if (pStops != null) pStops.first()
        else mixColor(body, light, if (!palette.isDark && !action) .50f else recipe.highlight)
    val lower = if (pStops != null) pStops.last()
        else semanticDeep?.let { mixColor(body, it, recipe.shade) }
            ?: clayLowerTone(palette, body, action, rank, recipe.shade)
    var result = this
    // Shadows belong outside the outline. No spread means no coloured border around corners.
    if (drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = (if (palette.isDark) recipe.featherDp * .45f else recipe.featherDp + if (rank == ClayRank.Card) 3f else 1f).dp, spread = 0.dp,
        color = shadow.copy(alpha = if (palette.isDark) .16f else .24f),
        offset = DpOffset(0.dp, (if (palette.isDark) recipe.dropDp * .35f else recipe.dropDp + if (rank == ClayRank.Card) 2f else 1f).dp)))
    // A close contact shadow anchors the inflated body independently of its soft cast shadow.
    if (drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = (recipe.dropDp * .65f + 1f).dp, spread = 0.dp,
        color = shadow.copy(alpha = if (palette.isDark) .10f else .14f),
        offset = DpOffset(0.dp, (recipe.dropDp * .6f).dp)))
    // A compact, rounded extrusion behind the body gives cards and controls a
    // physical lower wall. It is draw-only: touch targets and layout stay intact.
    if (palette.isDark && drop && !inset && !action && rank == ClayRank.Card) {
        // A shape-masked lower wall, not a blurred or rectangular shadow. It is
        // behind the face and is allowed to extend into the card spacing.
        result = result.darkClayPerimeter(shape, ClayEngineSpec.darkExtrusionDp(level, recipe.pressure))
    } else if (palette.isDark && drop && !inset) result = result.dropShadow(shape, Shadow(
        radius = 1.dp, spread = 0.dp,
        color = Color(0xFF07080A),
        offset = DpOffset(0.dp, ClayEngineSpec.darkExtrusionDp(level, recipe.pressure).dp)))
    // Clay remains softly sculpted, while actions and selected neutral controls
    // share the midpoint-balanced two-tone treatment used by the page backdrop.
    val tones = if (selectedNeutral) {
        listOf(
            mixColor(body, light, if (palette.isDark) .14f else .30f),
            body,
            mixColor(body, palette.primarySoft, if (palette.isDark) .18f else .20f)
        )
    } else {
        listOf(
            if (inset) mixColor(body, shadow, .025f) else upper,
            body,
            if (inset) mixColor(body, light, .08f) else lower
        )
    }
    val bodyBrush = when {
        selectedNeutral -> gradient.balancedBrush(tones.first(), tones.last())
        fill == palette.primary -> gradient.balancedBrush(palette.primary, palette.safePrimaryGradientEnd())
        action -> gradient.balancedBrush(upper, lower)
        pStops != null -> gradient.brush(pStops)
        else -> gradient.brush(tones)
    }
    // Neutral dark raised forms use a cached, shape-clipped convex face. There
    // is no decorative texture: light and shade describe the surface itself.
    // Multi-colour pigment cards get their own cached lit face with a hue-tinted
    // top pool, so neighbouring cards read as distinct inflated pastel volumes.
    result = if (pStops != null && !inset)
        result.pigmentClayFace(shape, bodyBrush, pStops.last(), if (palette.isDark) .10f else .28f)
    else if (palette.isDark && !inset && !action && !selectedNeutral && gradient == MgsGradient.DIAGONAL)
        result.darkClayConvexFace(shape, bodyBrush, palette.primary)
    else result.background(bodyBrush, shape)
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
            color = light.copy(alpha = if (pStops != null) (if (palette.isDark) .16f else .50f)
                else if (palette.isDark) .26f else if (action) .35f else .82f),
            offset = DpOffset((shoulder * .42f).dp, (shoulder * .48f).dp)))
            .innerShadow(shape, Shadow(radius = shoulder.dp, spread = 0.dp,
            color = shadow.copy(alpha = if (palette.isDark) .44f else .26f),
            offset = DpOffset((-shoulder * .38f).dp, (-shoulder * .48f).dp)))
            .innerShadow(shape, Shadow(radius = (recipe.bevelDp * 2f).dp, spread = 0.dp,
                color = light.copy(alpha = if (palette.isDark) .18f else if (action) .22f else .42f),
                offset = DpOffset(0.dp, 0.dp)))
    }
    if (selectedNeutral) {
        result = result.border(1.25.dp, palette.primary, shape)
    } else if (neutral && rank == ClayRank.Card && !inset && !action) {
        result = result.border(.75.dp,
            palette.edge.copy(alpha = if (palette.isDark) .82f else .68f), shape)
    }
    return result
}

/** Continuous rounded underside in the same outline as the face. Cached paths
 * keep text sharp and avoid offscreen content layers. No effect on other materials. */
private fun Modifier.darkClayPerimeter(shape: Shape, depthDp: Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val boundary = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val wall = Brush.horizontalGradient(listOf(Color(0xFF08090B), Color(0xFF1D2026),
        Color(0xFF15171B), Color(0xFF08090B)))
    val lowerShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .20f)))
    val offset = depthDp.dp.toPx()
    onDrawBehind {
        translate(top = offset) {
            clipPath(boundary) { drawRect(wall); drawRect(lowerShade) }
        }
    }
}

/** Smooth, cached face illumination clipped to the same outline as the bevel.
 * A broad overhead pool and restrained side falloff imply convexity across the
 * face, rather than drawing stripes, dots, or a narrow painted rim. */
private fun Modifier.darkClayConvexFace(shape: Shape, base: Brush, accent: Color): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val clip = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val lightCenter = Offset(size.width * .5f, size.height * .12f)
    val pool = Brush.radialGradient(
        listOf(Color.White.copy(alpha = .045f), Color.Transparent),
        center = lightCenter, radius = maxOf(size.width * .72f, size.height * .60f, 1f)
    )
    // A second, low-alpha pool in the active palette's primary hue gives dark
    // clay volumes a coloured overhead sheen rather than flat graphite.
    val colourPool = Brush.radialGradient(
        listOf(accent.copy(alpha = .065f), Color.Transparent),
        center = Offset(size.width * .18f, size.height * .04f),
        radius = maxOf(size.width * .85f, size.height * .55f, 1f)
    )
    val edges = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .20f),
        Color.Transparent, Color.Transparent, Color.Black.copy(alpha = .24f)))
    onDrawBehind {
        clipPath(clip) {
            drawRect(base)
            drawRect(pool)
            drawRect(colourPool)
            drawRect(edges)
        }
    }
}

/** Cached, shape-clipped multi-colour clay face: three-stop gradient plus a
 * broad top-left light pool and a hue-tinted lower edge. No texture or image. */
private fun Modifier.pigmentClayFace(
    shape: Shape, base: Brush, shade: Color, crownAlpha: Float
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val clip = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val crown = Brush.radialGradient(
        listOf(Color.White.copy(alpha = crownAlpha), Color.Transparent),
        center = Offset(size.width * .22f, size.height * .04f),
        radius = maxOf(size.width * .95f, size.height * .70f, 1f)
    )
    val lower = Brush.verticalGradient(listOf(Color.Transparent, shade.copy(alpha = .18f)))
    onDrawBehind {
        clipPath(clip) {
            drawRect(base)
            drawRect(crown)
            drawRect(lower)
        }
    }
}

// Neutral dark plates shade toward black rather than the accent, so stronger
// relief cannot wash the matte black surfaces with lavender.
internal fun clayLowerTone(palette: MgsPalette, body: Color, action: Boolean, rank: ClayRank, shade: Float): Color {
    val target = if (palette.isDark && !action) Color.Black else if (action) palette.primaryDeep else palette.primary
    val amount = if (!palette.isDark && !action) { if (rank == ClayRank.Card) .16f else .10f } else shade
    return mixColor(body, target, amount)
}

internal fun claySubtoneFill(palette: MgsPalette, subtone: ClaySubtone): Color {
    if (palette.material != MgsMaterial.CLAY) return palette.surface
    val tint = Color(when (subtone) {
        ClaySubtone.LAVENDER -> ClayEngineSpec.LILAC_ARGB
        ClaySubtone.PERIWINKLE -> ClayEngineSpec.PERIWINKLE_ARGB
        ClaySubtone.BLUSH -> ClayEngineSpec.BLUSH_ARGB
    })
    // Dark mode takes a restrained palette-tinted wash instead of a pastel,
    // so cards keep their depth while still carrying the chosen colour family.
    if (palette.isDark) {
        return mixColor(palette.surface, mixColor(palette.primarySoft, tint, .25f), .12f)
    }
    // The chosen palette remains authoritative; subtones should not repaint Rose as lavender.
    return mixColor(mixColor(palette.surface, tint, .32f), Color.White, .05f)
}
