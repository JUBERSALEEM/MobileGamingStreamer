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
 * Neumorphic surface: one tone, a light shadow up-left and a dark shadow down-right.
 *
 * Depth is continuous, from [MgsSurfaceState.depth] (0 raised, 1 pressed-in). The
 * outer shadows fade out as the inner shadows fade in, so a press visibly moves the
 * light source across the surface, not just the shade. Concave relief is depth 1.
 *
 * Two shadows need framework Paint.setShadowLayer, one layer each. Compose
 * Modifier.shadow gives one shadow only, so it cannot produce this.
 *
 * A hybrid border (1dp) gives non-text contrast for the edge, following the
 * accessibility guidance for neumorphism. Selected surfaces take an accent border.
 * Drawn behind content in drawWithCache, so text is never inside a shadow.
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
): Modifier {
    val recipe = MgsStyleEngine.recipe(palette)
    val fillArgb = fill.toArgb()
    val lightArgb = palette.clayHighlight.copy(alpha = NeuTokens.LIGHT_ALPHA).toArgb()
    val darkArgb = palette.clayShadow.copy(alpha = NeuTokens.shadeAlpha(palette.isDark)).toArgb()
    val concave = relief == ClayRelief.Concave
    // Extrude scales only the raised shadow; the inset shadow keeps its shipped depth.
    val raisedOffset = NeuTokens.offsetDp(rank, lift) * extrude
    val raisedBlur = NeuTokens.blurDp(rank, lift) * extrude
    val depth = if (concave) 1f else state.depth
    val selected = state.selected
    val borderArgb = if (selected) recipe.accent.toArgb() else recipe.hybridBorder.toArgb()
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
        // Outer shadows: light up-left, dark down-right. Alpha is set per draw by depth.
        val lightShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = fillArgb }
        val darkShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = fillArgb }
        // Inner shadows: the ring's shadow falls onto the inside of the shape.
        val innerDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = black }
        val innerLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = black }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (if (selected) MgsStyleEngine.SELECTED_BORDER_DP else MgsStyleEngine.HYBRID_BORDER_DP) * density
            color = borderArgb
        }

        onDrawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            val raisedWeight = if (drop && !concave) 1f - depth else 0f
            val insetWeight = depth

            if (raisedWeight > WEIGHT_EPSILON) {
                lightShadow.setShadowLayer(dBlur.coerceAtLeast(0.1f), -dOff, -dOff, argbWithWeight(lightArgb, raisedWeight))
                darkShadow.setShadowLayer(dBlur.coerceAtLeast(0.1f), dOff, dOff, argbWithWeight(darkArgb, raisedWeight))
                canvas.drawPath(path, lightShadow)
                canvas.drawPath(path, darkShadow)
            }
            canvas.drawPath(path, fillPaint)
            if (insetWeight > WEIGHT_EPSILON) {
                innerDark.setShadowLayer(iBlur.coerceAtLeast(0.1f), iOff, iOff, argbWithWeight(darkArgb, insetWeight))
                innerLight.setShadowLayer(iBlur.coerceAtLeast(0.1f), -iOff, -iOff, argbWithWeight(lightArgb, insetWeight))
                canvas.save()
                canvas.clipPath(path)
                canvas.drawPath(ring, innerDark)
                canvas.drawPath(ring, innerLight)
                canvas.restore()
            }
            if (rim) {
                canvas.drawPath(path, borderPaint)
            }
        }
    }
}

private const val WEIGHT_EPSILON = 0.01f

/** Scales the alpha of an ARGB colour by [weight] (0..1), keeping its RGB. */
private fun argbWithWeight(argb: Int, weight: Float): Int {
    val alpha = ((argb ushr 24) and 0xFF) * weight.coerceIn(0f, 1f)
    return ((alpha.toInt() and 0xFF) shl 24) or (argb and 0x00FFFFFF)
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
