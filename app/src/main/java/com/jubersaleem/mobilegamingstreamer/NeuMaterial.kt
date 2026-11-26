package com.jubersaleem.mobilegamingstreamer

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/**
 * Neumorphic surface: one tone, an up-left light shadow and a down-right dark
 * shadow. Concave (inset) surfaces are a flat tone with the same two shadows drawn
 * inside the shape.
 *
 * Two shadows are needed, so this uses framework Paint.setShadowLayer, one layer
 * per shadow, which is why it is not Compose Modifier.shadow (one shadow only).
 * Inset shadows use a hole path (ring with an even-odd fill) clipped to the shape,
 * so only the shadow that falls inside the shape is visible.
 *
 * No rim: neumorphism is defined by the shadows alone. Drawn behind content in
 * drawWithCache, so text is never inside a shadow.
 */
fun Modifier.neumorphicMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    lift: Boolean,
    drop: Boolean,
    @Suppress("UNUSED_PARAMETER") rim: Boolean
): Modifier {
    val fillArgb = fill.toArgb()
    val lightArgb = palette.clayHighlight.copy(alpha = NeuTokens.LIGHT_ALPHA).toArgb()
    val darkArgb = palette.clayShadow.copy(alpha = NeuTokens.shadeAlpha(palette.isDark)).toArgb()
    val concave = relief == ClayRelief.Concave
    val raisedOffset = NeuTokens.offsetDp(rank, lift)
    val raisedBlur = NeuTokens.blurDp(rank, lift)
    return this.drawWithCache {
        val density = this.density
        val dOff = raisedOffset * density
        val dBlur = raisedBlur * density
        val iOff = NeuTokens.INSET_OFFSET_DP * density
        val iBlur = NeuTokens.INSET_BLUR_DP * density
        val w = size.width
        val h = size.height
        val path = androidPath(shape.createOutline(size, layoutDirection, this))
        // Hole ring: the shape's outside, extended past its edges by the shadow reach.
        val margin = (iBlur + iOff) * 2f + 4f
        val ring = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(-margin, -margin, w + margin, h + margin, Path.Direction.CW)
            addPath(path)
        }
        val black = 0xFF000000.toInt()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillArgb
        }
        val lightShadow = shadowPaint(fillArgb, lightArgb, dBlur, -dOff, -dOff)
        val darkShadow = shadowPaint(fillArgb, darkArgb, dBlur, dOff, dOff)
        // Inner shadows: the ring's shadow falls onto the inside of the shape.
        val innerDark = shadowPaint(black, darkArgb, iBlur, iOff, iOff)
        val innerLight = shadowPaint(black, lightArgb, iBlur, -iOff, -iOff)

        onDrawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            if (concave) {
                canvas.drawPath(path, fillPaint)
                canvas.save()
                canvas.clipPath(path)
                canvas.drawPath(ring, innerDark)
                canvas.drawPath(ring, innerLight)
                canvas.restore()
            } else {
                if (drop) {
                    canvas.drawPath(path, lightShadow)
                    canvas.drawPath(path, darkShadow)
                }
                canvas.drawPath(path, fillPaint)
            }
        }
    }
}

private fun shadowPaint(paintArgb: Int, shadowArgb: Int, blurPx: Float, dx: Float, dy: Float): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = paintArgb
        setShadowLayer(blurPx.coerceAtLeast(0.1f), dx, dy, shadowArgb)
    }

private fun androidPath(outline: Outline): Path = Path().apply {
    when (outline) {
        is Outline.Rounded -> {
            val rr = outline.roundRect
            addRoundRect(
                RectF(rr.left, rr.top, rr.right, rr.bottom),
                floatArrayOf(
                    rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y,
                    rr.topRightCornerRadius.x, rr.topRightCornerRadius.y,
                    rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y,
                    rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y
                ),
                Path.Direction.CW
            )
        }
        is Outline.Rectangle -> addRect(
            outline.rect.left, outline.rect.top, outline.rect.right, outline.rect.bottom,
            Path.Direction.CW
        )
        is Outline.Generic -> addPath(outline.path.asAndroidPath())
    }
}
