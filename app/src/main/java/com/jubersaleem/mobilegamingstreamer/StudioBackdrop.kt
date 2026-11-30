package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.max

/** Root and glass ambient sample share exactly the same coordinate field. */
internal fun DrawScope.drawStudioBackdrop(p: MgsPalette, extent: Size, style: MgsStyleSettings) {
    drawRect(Brush.linearGradient(listOf(p.background, p.backgroundDeep, p.surfaceDeep),
        start = Offset.Zero, end = Offset(extent.width, extent.height)), size = extent)
    if (style.wallpaper.spots) {
        val radius = max(extent.width, extent.height) * 0.68f * style.wallpaper.spotRadiusScale
        val positions = listOf(Offset(.14f, .12f), Offset(.86f, .20f), Offset(.20f, .84f))
        positions.forEachIndexed { index, fraction ->
            val tint = if (index == 1) p.accent else p.primary
            val at = Offset(fraction.x * extent.width, fraction.y * extent.height)
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = if (p.isDark) .10f else .12f),
                tint.copy(alpha = 0f)), at, radius), radius, at)
        }
    }
    // Neu's architectural grid is part of the supplied reference, not a new setting.
    if (p.material == MgsMaterial.NEUMORPHISM && !style.wallpaper.grid) {
        val step = 28f * density
        val ink = p.primary.copy(alpha = if (p.isDark) .07f else .045f)
        var x = 0f
        while (x < extent.width) { drawLine(ink, Offset(x, 0f), Offset(x, extent.height), 1f); x += step }
        var y = 0f
        while (y < extent.height) { drawLine(ink, Offset(0f, y), Offset(extent.width, y), 1f); y += step }
    }
}
