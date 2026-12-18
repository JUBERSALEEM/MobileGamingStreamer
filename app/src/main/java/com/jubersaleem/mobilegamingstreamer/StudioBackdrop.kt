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
            listOf(Color(0xFF22B8C9), Color(0xFFF2A45C), Color(0xFF9F80ED)).forEachIndexed { i, colour ->
                val at = Offset(extent.width * (.1f + i * .4f), extent.height * (.15f + i * .32f))
                val radius = extent.width * .95f
                drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = if (p.isDark) .28f else .38f), Color.Transparent), at, radius), radius, at)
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
        val colours = listOf(Color(0xFFD96CEB), Color(0xFF20CBE1), Color(0xFF8272EF))
        val radius = minOf(extent.width, extent.height) * 1.15f
        pools.forEachIndexed { index, location ->
            val at = Offset(location.x * extent.width, location.y * extent.height)
            val alpha = if (p.isDark) .30f else if (aurora) .66f else .48f
            val colour = colours[index]
            drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), Color.Transparent), at, radius), radius, at)
        }
        val ribbon = androidx.compose.ui.graphics.Path().apply {
            moveTo(-extent.width * .2f, extent.height * .58f)
            cubicTo(extent.width * .30f, extent.height * .22f,
                extent.width * .72f, extent.height * .82f, extent.width * 1.2f, extent.height * .35f)
        }
        drawPath(ribbon, brush = Brush.linearGradient(listOf(
            Color(0xFFD966E9).copy(alpha = if (p.isDark) .10f else .13f),
            Color(0xFF32C5E7).copy(alpha = if (p.isDark) .14f else .18f))),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = extent.width * .42f))
        return
    }
    drawRect(pageBrush, size = extent)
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
        val colour = colours[index % colours.size]
        val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = alpha), colour.copy(alpha = 0f)), at, radius),
            radius, at)
    }
}
