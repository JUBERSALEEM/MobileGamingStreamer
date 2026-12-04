package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.max

/** One deterministic field for the page and Glass sampler. Every wallpaper choice
 * now changes geometry/colour, rather than just enlarging a barely visible spot.
 */
internal fun DrawScope.drawStudioBackdrop(p: MgsPalette, extent: Size, style: MgsStyleSettings) {
    val neu = p.material == MgsMaterial.NEUMORPHISM
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    val base = p.background
    if (style.wallpaper == MgsWallpaper.SOFT_MATTE || style.wallpaper == MgsWallpaper.TACTICAL_GRID) {
        if (neu) drawRect(Brush.verticalGradient(listOf(p.background, p.backgroundDeep)), size = extent)
        else drawRect(base, size = extent)
        return // Grid is drawn once by drawMgsRootBackground, including inside Glass.
    }
    if (glass) {
        // A single cool ambient field. All app plates sample this same coordinate
        // system; no card restarts a loud pink/cyan gradient at its own top-left.
        drawRect(style.gradient.brush(listOf(base, p.backgroundDeep)), size = extent)
        val aurora = style.wallpaper == MgsWallpaper.AURORA
        val pools = listOf(Offset(.08f, .12f), Offset(.92f, .48f), Offset(.24f, .94f))
        val colours = listOf(Color(0xFF9DBFE5), Color(0xFFA4DDDE), Color(0xFFBBBDE5))
        val radius = minOf(extent.width, extent.height) * 1.15f
        pools.forEachIndexed { index, location ->
            val at = Offset(location.x * extent.width, location.y * extent.height)
            val alpha = if (p.isDark) .18f else if (aurora) .42f else .26f
            val colour = colours[index]
            drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), Color.Transparent), at, radius), radius, at)
        }
        return
    }
    drawRect(style.gradient.brush(listOf(base,
        mixColor(base, p.backgroundDeep, if (glass) .65f else .28f))), size = extent)
    val aurora = style.wallpaper == MgsWallpaper.AURORA
    val referenceGlass = glass && !p.isDark && style.wallpaper == MgsWallpaper.AMBIENT
    val positions = if (referenceGlass) listOf(Offset(.06f, .40f), Offset(.96f, .36f), Offset(.22f, .88f))
        else if (aurora) listOf(Offset(.02f, .25f), Offset(.96f, .42f), Offset(.25f, .85f), Offset(.75f, .03f))
        else listOf(Offset(.08f, .16f), Offset(.92f, .26f), Offset(.20f, .88f))
    // Narrow portrait screens need separate colour pools, not three huge overlapping
    // height-sized washes which average into grey lavender behind every glass plate.
    val radius = if (referenceGlass) minOf(extent.width, extent.height) * 1.05f
        else max(extent.width, extent.height) * if (aurora) .42f else .62f
    val colours = listOf(Color(GlassEngineSpec.LIGHT_PINK_ARGB), Color(GlassEngineSpec.LIGHT_CYAN_ARGB),
        Color(GlassEngineSpec.LIGHT_VIOLET_ARGB), p.primary)
    val alpha = when {
        referenceGlass -> .78f
        glass && p.isDark -> if (aurora) .30f else .22f
        glass -> if (aurora) .60f else .46f
        neu -> if (aurora) .10f else .045f
        p.isDark -> if (aurora) .16f else .07f
        else -> if (aurora) .22f else .09f
    }
    positions.forEachIndexed { index, fraction ->
        val colour = if (glass || aurora) colours[index % colours.size] else p.primary
        val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), colour.copy(alpha = 0f)), at, radius),
            radius, at)
    }
}
