package com.jubersaleem.mobilegamingstreamer

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/** Dedicated Neu adapter: continuous material, paired extrusion, carved wells.
 * Cached feathered paths avoid bitmap bevels and hardware-dependent shadow blur.
 * No Glass sampler/tint or Clay dome is called by this renderer.
 */
fun Modifier.neumorphicMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    lift: Boolean,
    drop: Boolean,
    rim: Boolean,
    state: MgsSurfaceState,
    extrude: Float = 1f
): Modifier = drawWithCache {
    val geometry = Path(outlinePath(shape.createOutline(size, layoutDirection, this)).asAndroidPath())
    val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
    val recipe = NeuEngineSpec.resolve(level, palette.isDark, relief == ClayRelief.Concave,
        state.selected, state.pressed, extrude, lift)
    val neutral = fill == palette.surface || fill == palette.elevated || fill == palette.inset ||
        fill == palette.surfaceDeep || fill == palette.background || fill == palette.backgroundDeep
    // Every ordinary raised plate matches the page. Semantic/action fills retain their ink pair.
    val base = if (neutral) palette.surface else fill
    val light = if (palette.isDark) palette.highlight else Color.White
    val shade = if (neutral) palette.clayShadow else palette.primaryDeep
    val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = base.toArgb() }
    val feather = recipe.featherDp * density
    val shadowOffset = recipe.offsetDp * density
    val height = size.height.coerceAtLeast(1f)
    val width = size.width.coerceAtLeast(1f)
    // 12 cached nested silhouettes in each direction approximate diffuse paired shadows.
    // Clip-out below prevents any shadow colour from covering the surface/content.
    val shadows = (12 downTo 1).flatMap { step ->
        val fraction = step / 12f
        listOf(-1f, 1f).map { direction ->
            val translated = Path(geometry).apply { offset(direction * shadowOffset, direction * shadowOffset) }
            val colour = if (direction < 0f) light else shade
            val strength = if (direction < 0f) recipe.lightAlpha else recipe.shadeAlpha
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = feather * fraction
                color = colour.copy(alpha = strength * .13f * (1f - recipe.depth)).toArgb()
            }
            translated to paint
        }
    }
    fun inner(colour: Color, reverse: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = recipe.insetDp * density * 2f
        val start = if (reverse) width else 0f
        val top = if (reverse) height else 0f
        shader = LinearGradient(start, top, width - start, height - top,
            intArrayOf(colour.copy(alpha = recipe.depth * (if (reverse) recipe.lightAlpha else recipe.shadeAlpha * 1.6f)).toArgb(),
                colour.copy(alpha = 0f).toArgb()), floatArrayOf(0f, .66f), Shader.TileMode.CLAMP)
    }
    val insetShade = inner(shade, false)
    val insetLight = inner(light, true)
    val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * .65f
        color = palette.edge.copy(alpha = .14f).toArgb()
    }
    onDrawBehind {
        val canvas = drawContext.canvas.nativeCanvas
        if (drop && recipe.depth < 1f) {
            val saved = canvas.save()
            try {
                canvas.clipOutPath(geometry)
                shadows.forEach { (path, paint) -> canvas.drawPath(path, paint) }
            } finally { canvas.restoreToCount(saved) }
        }
        canvas.drawPath(geometry, basePaint)
        val saved = canvas.save()
        try {
            canvas.clipPath(geometry)
            if (recipe.depth > 0f) {
                canvas.drawPath(geometry, insetShade)
                canvas.drawPath(geometry, insetLight)
            }
            if (rim) canvas.drawPath(geometry, edge)
        } finally { canvas.restoreToCount(saved) }
    }
}
