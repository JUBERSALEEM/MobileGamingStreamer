package com.jubersaleem.mobilegamingstreamer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** One deterministic field for the page and Glass sampler. Every wallpaper choice
 * now changes geometry/colour, rather than just enlarging a barely visible spot.
 */
@Composable
internal fun rememberStudioBackdropBrush(palette: MgsPalette, style: MgsStyleSettings): Brush =
    remember(palette, style.gradient) { studioBackdropBrush(palette, style.gradient) }

/** Shared root gradient; the dark endpoint stays below card luminance and the
 * light endpoint remains a soft tint of the selected palette, never a scrim. */
internal fun studioBackdropBrush(palette: MgsPalette, gradient: MgsGradient): Brush {
    val end = if (palette.isDark) {
        mixColor(palette.background, palette.surface, .56f)
    } else {
        mixColor(palette.background, palette.backgroundDeep, .72f)
    }
    return gradient.balancedBrush(palette.background, end)
}

internal fun DrawScope.drawStudioBackdrop(
    p: MgsPalette,
    extent: Size,
    style: MgsStyleSettings,
    backdropBrush: Brush? = null
) {
    val neu = p.material == MgsMaterial.NEUMORPHISM
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    // The page root is deliberately distinct from cards. The cached two-tone
    // field follows the current light/dark palette and never samples game pixels.
    val base = p.background
    val pageBrush = backdropBrush ?: studioBackdropBrush(p, style.gradient)
    if (style.wallpaper == MgsWallpaper.CONTOUR_SILK || style.wallpaper == MgsWallpaper.PRISM_BLOOM) {
        drawRect(pageBrush, size = extent)
        val prism = style.wallpaper == MgsWallpaper.PRISM_BLOOM
        if (prism) {
            listOf(GlassEngineSpec.ELECTRIC_BLUE_ARGB, GlassEngineSpec.CYAN_ARGB, GlassEngineSpec.INDIGO_ARGB)
                .forEachIndexed { i, argb ->
                    val at = Offset(extent.width * (.1f + i * .4f), extent.height * (.15f + i * .32f))
                    val radius = extent.width * .95f
                    val alpha = if (p.isDark) .14f else .20f
                    val colour = Color(argb)
                    drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), Color.Transparent), at, radius), radius, at)
                }
        }
        repeat(12) { index ->
            val y = extent.height * (index - 2) / 8f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(-extent.width * .1f, y)
                cubicTo(extent.width * .25f, y - extent.height * .18f,
                    extent.width * .65f, y + extent.height * .22f, extent.width * 1.1f, y + extent.height * .04f)
            }
            drawPath(path, (if (p.isDark) Color.White else Color(0xFF425B70)).copy(alpha = if (prism) .09f else .12f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
        }
        return
    }
    if (style.wallpaper == MgsWallpaper.SOFT_MATTE || style.wallpaper == MgsWallpaper.TACTICAL_GRID) {
        // These two choices intentionally stay matte; the palette root still
        // sits below the raised cards in both modes.
        drawRect(base, size = extent)
        return // Grid is drawn once by drawMgsRootBackground, including inside Glass.
    }
    if (glass) {
        // Rich colour exists behind the panes, not painted over each pane.
        // Shared curves give the frosted sample and curved edge something to refract.
        drawRect(pageBrush, size = extent)
        val aurora = style.wallpaper == MgsWallpaper.AURORA
        val pools = listOf(Offset(.08f, .12f), Offset(.92f, .48f), Offset(.24f, .94f))
        val colours = listOf(
            Color(GlassEngineSpec.ELECTRIC_BLUE_ARGB),
            Color(GlassEngineSpec.CYAN_ARGB),
            Color(GlassEngineSpec.INDIGO_ARGB)
        )
        val radius = minOf(extent.width, extent.height) * 1.15f
        pools.forEachIndexed { index, location ->
            val at = Offset(location.x * extent.width, location.y * extent.height)
            val alpha = if (p.isDark) .18f else if (aurora) .36f else .28f
            val colour = colours[index]
            drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), Color.Transparent), at, radius), radius, at)
        }
        val ribbon = androidx.compose.ui.graphics.Path().apply {
            moveTo(-extent.width * .2f, extent.height * .58f)
            cubicTo(extent.width * .30f, extent.height * .22f,
                extent.width * .72f, extent.height * .82f, extent.width * 1.2f, extent.height * .35f)
        }
        drawPath(ribbon, brush = Brush.linearGradient(listOf(
            Color(GlassEngineSpec.ELECTRIC_BLUE_ARGB).copy(alpha = if (p.isDark) .045f else .065f),
            Color(GlassEngineSpec.CYAN_ARGB).copy(alpha = if (p.isDark) .055f else .075f))),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = extent.width * .34f))
        return
    }
    // Light-mode multi-colour clay gets the reference's soft lavender-white
    // field with pastel pigment pools, so the page root and every card share
    // one coherent pastel family instead of a cold grey canvas.
    if (!p.isDark && p.material == MgsMaterial.CLAY) {
        drawRect(pageBrush, size = extent)
        drawRect(Color(0xFFF7F4FD).copy(alpha = .55f), size = extent)
        val pastelPools = listOf(
            Offset(.05f, .10f) to ClayPigment.Lavender,
            Offset(.90f, .18f) to ClayPigment.Blush,
            Offset(.15f, .62f) to ClayPigment.Sky,
            Offset(.88f, .78f) to ClayPigment.Mint,
            Offset(.45f, .96f) to ClayPigment.Butter
        )
        val pastelRadius = max(extent.width, extent.height) * .48f
        pastelPools.forEach { (fraction, pigment) ->
            val colour = pigment.stops(p)[1]
            val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = .20f), Color.Transparent), at, pastelRadius),
                pastelRadius, at
            )
        }
        return
    }
    drawRect(pageBrush, size = extent)
    val aurora = style.wallpaper == MgsWallpaper.AURORA
    val positions = if (aurora) listOf(Offset(.02f, .25f), Offset(.96f, .42f), Offset(.25f, .85f), Offset(.75f, .03f))
        else listOf(Offset(.08f, .16f), Offset(.92f, .26f), Offset(.20f, .88f))
    // Narrow portrait screens need separate colour pools, not huge overlapping
    // height-sized washes which average into grey behind every raised plate.
    val radius = max(extent.width, extent.height) * if (aurora) .42f else .62f
    // Derive every ambient pool from the active palette. Previously the three
    // default positions were fixed blue/cyan/indigo and p.primary (index 3)
    // was never drawn, so switching colour family barely changed the backdrop.
    val colours = listOf(
        p.primary,
        p.accent,
        p.secondary,
        mixColor(p.primary, Color(GlassEngineSpec.INDIGO_ARGB), .45f)
    )
    val alpha = when {
        neu -> if (aurora) .12f else .06f
        p.isDark -> if (aurora) .22f else .11f
        else -> if (aurora) .26f else .14f
    }
    positions.forEachIndexed { index, fraction ->
        val colour = colours[index % colours.size]
        val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), colour.copy(alpha = 0f)), at, radius),
            radius, at)
    }
}
