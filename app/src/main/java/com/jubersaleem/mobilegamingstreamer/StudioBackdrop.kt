package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.max

/** Root and glass ambient sample share exactly the same coordinate field. */
internal fun DrawScope.drawStudioBackdrop(p: MgsPalette, extent: Size, style: MgsStyleSettings) {
    if (p.material == MgsMaterial.CLAY) {
        // Clay lives on a pale opaque stage, never the Glass transmission field.
        drawRect(Brush.linearGradient(listOf(p.background,
            mixColor(p.background, p.backgroundDeep, .24f)),
            start = Offset.Zero, end = Offset(extent.width, extent.height)), size = extent)
        if (style.wallpaper.spots) {
            val at = Offset(extent.width * .25f, extent.height * .35f)
            val radius = max(extent.width, extent.height) * .70f
            drawCircle(Brush.radialGradient(listOf(p.primary.copy(alpha = if (p.isDark) .04f else .07f),
                p.primary.copy(alpha = 0f)), at, radius), radius, at)
        }
        return
    }
    if (p.material == MgsMaterial.NEUMORPHISM) {
        // Identical page/surface family is required for convincing extrusion.
        drawRect(p.surface, size = extent)
        return
    }
    drawRect(Brush.linearGradient(listOf(p.background, p.backgroundDeep, p.surfaceDeep),
        start = Offset.Zero, end = Offset(extent.width, extent.height)), size = extent)
    if (style.wallpaper.spots) {
        val radius = max(extent.width, extent.height) * 0.68f * style.wallpaper.spotRadiusScale
        val positions = listOf(Offset(.14f, .12f), Offset(.86f, .20f), Offset(.20f, .84f))
        positions.forEachIndexed { index, fraction ->
            val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
            val tint = if (glass && !p.isDark) when (index) {
                0 -> Color(GlassEngineSpec.LIGHT_PINK_ARGB)
                1 -> Color(GlassEngineSpec.LIGHT_CYAN_ARGB)
                else -> Color(GlassEngineSpec.LIGHT_VIOLET_ARGB)
            } else if (index == 1) p.accent else p.primary
            val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = if (p.isDark) .10f else if (glass) .42f else .10f),
                tint.copy(alpha = 0f)), at, radius), radius, at)
        }
    }
}
