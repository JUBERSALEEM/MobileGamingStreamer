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

/** Native port of the supplied three-engine CSS. No content is blurred/shadowed.
 * Paths, shaders and paints are cached per geometry/palette. No bevel bitmaps,
 * frame timers, network dependencies, or allocations in the drawing callback.
 * Glass uses the existing ambient-backdrop sampler underneath this optical skin;
 * it does not claim to refract arbitrary scrolling content or be Apple's material.
 */
internal fun Modifier.studioSurface(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    state: MgsSurfaceState,
    drop: Boolean = true,
    lift: Boolean = false,
    extrusion: Float = 1f
): Modifier = drawWithCache {
    val path = Path(outlinePath(shape.createOutline(size, layoutDirection, this)).asAndroidPath())
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val unit = density
    val glass = palette.material == MgsMaterial.GLASS || palette.material == MgsMaterial.HYBRID
    val neu = palette.material == MgsMaterial.NEUMORPHISM
    val inset = relief == ClayRelief.Concave || (neu && state.selected)
    val press = if (inset) 1f else state.pressed.coerceIn(0f, 1f)
    val dark = palette.isDark
    val accent = fill == palette.primary
    val light = if (dark) palette.highlight else Color.White
    val shade = if (accent) palette.primaryDeep else palette.clayShadow
    val top = mixColor(fill, light, if (dark) 0.12f else if (neu) 0.36f else 0.56f)
    val bottom = mixColor(fill, shade, if (dark) 0.22f else if (neu) 0.16f else 0.32f)
    val fillOpacity = if (glass && !accent) if (dark) 0.62f else 0.40f else 1f
    fun paint() = Paint(Paint.ANTI_ALIAS_FLAG)
    fun ellipse(colors: IntArray, stops: FloatArray, x: Float, y: Float, rx: Float, ry: Float): Shader =
        RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(rx.coerceAtLeast(1f), ry.coerceAtLeast(1f)); postTranslate(x, y) })
        }
    val base = paint().apply {
        shader = if (neu || inset) LinearGradient(0f, 0f, w, h,
            if (inset) bottom.toArgb() else top.copy(alpha = fillOpacity).toArgb(),
            if (inset) top.toArgb() else bottom.copy(alpha = fillOpacity).toArgb(), Shader.TileMode.CLAMP)
        else ellipse(intArrayOf(top.copy(alpha = fillOpacity).toArgb(), fill.copy(alpha = fillOpacity).toArgb(),
            bottom.copy(alpha = fillOpacity).toArgb()), floatArrayOf(0f, 0.54f, 1f), w * 0.22f, h * 0.08f, w * 1.25f, h * 1.05f)
    }
    val depth = when (rank) { ClayRank.Card -> 12f; ClayRank.Control -> 7f; ClayRank.Chip -> 3f } * unit
    val reach = depth * (if (lift) 1.2f else 1f) * extrusion
    val shadow = paint().apply {
        color = fill.toArgb()
        setShadowLayer((reach * 1.8f).coerceAtLeast(0.1f), if (neu) reach * 0.65f else 0f, reach * 0.85f,
            shade.copy(alpha = if (dark) 0.45f else if (neu) 0.30f else 0.34f).toArgb())
        alpha = ((1f - press) * 255).toInt()
    }
    val upperShadow = paint().apply {
        color = fill.toArgb()
        setShadowLayer((reach * 1.5f).coerceAtLeast(0.1f), -reach * 0.65f, -reach * 0.65f,
            light.copy(alpha = if (dark) 0.08f else 0.85f).toArgb())
        alpha = ((1f - press) * 255).toInt()
    }
    val ring = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        addRect(-reach * 8, -reach * 8, w + reach * 8, h + reach * 8, Path.Direction.CW)
        addPath(path)
    }
    val innerShade = paint().apply {
        color = Color.Black.toArgb()
        val offset = (if (inset) 4f else -6f) * unit
        setShadowLayer((if (inset) 8f else 13f) * unit, if (neu) offset else 0f, offset,
            shade.copy(alpha = if (inset) 0.40f else if (glass) 0.18f else 0.48f).toArgb())
    }
    val innerLight = paint().apply {
        color = Color.Black.toArgb()
        setShadowLayer(9f * unit, if (neu) -3f * unit else 0f, (if (inset) -4f else 6f) * unit,
            light.copy(alpha = if (dark) 0.12f else 0.76f).toArgb())
    }
    val dome = Path().apply {
        // Glass: asymmetric diagonal wave. Clay: broad arched pillow crown.
        moveTo(-w * 0.12f, h * 0.48f)
        cubicTo(w * 0.10f, -h * 0.38f, w * 0.74f, -h * 0.16f, w * 1.12f, h * (if (glass) 0.18f else 0.48f))
        cubicTo(w * 0.65f, h * 0.30f, w * 0.30f, h * 0.65f, -w * 0.12f, h * 0.48f)
        close()
    }
    val crown = paint().apply {
        shader = LinearGradient(0f, 0f, if (glass) w * 0.4f else 0f, h * 0.58f,
            light.copy(alpha = (if (dark) 0.14f else if (glass) 0.56f else 0.66f) * (1f - press)).toArgb(),
            light.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
    }
    val contour = paint().apply {
        shader = ellipse(intArrayOf(light.copy(alpha = if (dark) 0.12f else 0.45f).toArgb(),
            light.copy(alpha = 0f).toArgb()), floatArrayOf(0f, 1f), w * 0.14f, h * 0.08f, w, h * 0.88f)
    }
    onDrawBehind {
        val canvas = drawContext.canvas.nativeCanvas
        if (drop && !inset) {
            canvas.save()
            canvas.clipOutPath(path)
            if (neu) canvas.drawPath(path, upperShadow)
            canvas.drawPath(path, shadow)
            canvas.restore()
        }
        canvas.drawPath(path, base)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawPath(ring, innerShade)
        canvas.drawPath(ring, innerLight)
        if (!inset) {
            if (neu) canvas.drawPath(path, contour) else canvas.drawPath(dome, crown)
        }
        canvas.restore()
    }
}
