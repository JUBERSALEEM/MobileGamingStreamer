package com.jubersaleem.mobilegamingstreamer

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/** Clay-only adapter: opaque smooth pillows, coloured lower bevel, single soft drop.
 * Geometry/shaders/feathered shadows are cached; no bevel bitmap, mask blur or
 * setShadowLayer dependency. Never blurs content or samples the Glass wallpaper.
 */
internal fun Modifier.clayStudioMaterial(
    palette: MgsPalette, shape: Shape, fill: Color, relief: ClayRelief,
    rank: ClayRank, state: MgsSurfaceState, drop: Boolean, lift: Boolean
): Modifier = drawWithCache {
    val geometry = Path(outlinePath(shape.createOutline(size, layoutDirection, this)).asAndroidPath())
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val inset = relief == ClayRelief.Concave
    val action = fill == palette.primary || fill == palette.primaryDeep || fill == palette.danger || fill == palette.success
    val recipe = ClayEngineSpec.resolve(level, palette.isDark, action, inset, state.pressed, lift)
    val width = size.width.coerceAtLeast(1f)
    val height = size.height.coerceAtLeast(1f)
    val light = if (palette.isDark) palette.highlight else Color.White
    val shade = if (action) mixColor(fill, Color.Black, .30f) else palette.clayShadow
    val top = mixColor(fill, light, recipe.highlight)
    val bottom = mixColor(fill, shade, recipe.shade)
    val surface = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, height,
            intArrayOf((if (inset) bottom else top).toArgb(), fill.toArgb(),
                (if (inset) top else bottom).toArgb()), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    }
    val crown = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f,
            intArrayOf(light.copy(alpha = recipe.highlight * .40f * (1f - recipe.pressure)).toArgb(),
                light.copy(alpha = 0f).toArgb()), null, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(width * .85f, height * .9f)
                postTranslate(width * .4f, -height * .12f)
            })
        }
    }
    val shadows = (12 downTo 1).map { step ->
        val feather = step / 12f
        val path = Path(geometry).apply { offset(0f, recipe.dropDp * density) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = recipe.featherDp * density * feather
            color = shade.copy(alpha = (if (palette.isDark) .055f else .035f) * (1f - recipe.pressure)).toArgb()
        }
        path to paint
    }
    fun bevel(colour: Color, fromBottom: Boolean, strength: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = recipe.bevelDp * density * 2f
        shader = LinearGradient(0f, if (fromBottom) height else 0f, 0f, if (fromBottom) 0f else height,
            intArrayOf(colour.copy(alpha = strength).toArgb(), colour.copy(alpha = 0f).toArgb()),
            floatArrayOf(0f, .65f), Shader.TileMode.CLAMP)
    }
    val upperBevel = bevel(if (inset) shade else light, false, if (inset) .28f else recipe.highlight * .65f)
    val lowerBevel = bevel(if (inset) light else shade, true, if (inset) recipe.highlight * .50f else recipe.shade)
    onDrawBehind {
        val canvas = drawContext.canvas.nativeCanvas
        if (drop && !inset) {
            val saved = canvas.save()
            try {
                canvas.clipOutPath(geometry)
                shadows.forEach { (path, paint) -> canvas.drawPath(path, paint) }
            } finally { canvas.restoreToCount(saved) }
        }
        canvas.drawPath(geometry, surface)
        val saved = canvas.save()
        try {
            canvas.clipPath(geometry)
            if (!inset) canvas.drawPath(geometry, crown)
            canvas.drawPath(geometry, upperBevel)
            canvas.drawPath(geometry, lowerBevel)
        } finally { canvas.restoreToCount(saved) }
    }
}

internal fun claySubtoneFill(palette: MgsPalette, subtone: ClaySubtone): Color {
    if (palette.material != MgsMaterial.CLAY || palette.isDark) return palette.surface
    val tint = Color(when (subtone) {
        ClaySubtone.LAVENDER -> ClayEngineSpec.LILAC_ARGB
        ClaySubtone.PERIWINKLE -> ClayEngineSpec.PERIWINKLE_ARGB
        ClaySubtone.BLUSH -> ClayEngineSpec.BLUSH_ARGB
    })
    return mixColor(palette.surface, tint, .48f)
}
