package com.jubersaleem.mobilegamingstreamer.overlay

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import androidx.compose.ui.graphics.toArgb
import com.jubersaleem.mobilegamingstreamer.MgsMaterial
import com.jubersaleem.mobilegamingstreamer.MgsPalette

/** Hardware-safe native HUD skin. Only background pixels are translucent;
 * game capture is never sampled, blurred or read by this drawable.
 * Paths/shaders are rebuilt on bounds changes, not during each draw.
 */
internal class OverlayStudioDrawable(
    private val palette: MgsPalette,
    private val density: Float,
    active: Boolean = false,
    destructive: Boolean = false
) : GradientDrawable() {
    private val frame = RectF()
    private val clip = Path()
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lowerShade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radius = 18f * density
    private val glass = palette.material == MgsMaterial.GLASS || palette.material == MgsMaterial.HYBRID
    private val neu = palette.material == MgsMaterial.NEUMORPHISM

    init {
        orientation = if (glass) Orientation.TOP_BOTTOM else Orientation.TL_BR
        val top = if (destructive) palette.danger else if (active) palette.primary else if (neu) palette.surface else palette.elevated
        val bottom = if (destructive) palette.dangerDeep else if (active) palette.primaryDeep else if (neu) palette.surface else palette.surfaceDeep
        val alpha = if (glass) 0.94f else 1f // Readability over arbitrary games; not backdrop blur.
        colors = intArrayOf(top.copy(alpha = alpha).toArgb(), bottom.copy(alpha = alpha).toArgb())
        cornerRadius = radius
        setStroke(if (neu) 0 else density.toInt().coerceAtLeast(1), palette.edge.toArgb())
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        frame.set(bounds)
        clip.reset()
        if (glass) cornerRadius = minOf(frame.height() / 2f, 28f * density)
        clip.addRoundRect(frame, cornerRadius, cornerRadius, Path.Direction.CW)
        if (frame.isEmpty) return
        val clear = palette.highlight.copy(alpha = 0f).toArgb()
        sheen.shader = if (neu) LinearGradient(frame.left, frame.top, frame.right, frame.bottom,
            intArrayOf(palette.highlight.copy(alpha = 0.24f).toArgb(), clear), null, Shader.TileMode.CLAMP)
        else RadialGradient(frame.left + frame.width() * if (glass) 0.1f else 0.4f,
            frame.top - frame.height() * 0.3f, frame.width().coerceAtLeast(1f) * 0.85f,
            intArrayOf(palette.highlight.copy(alpha = if (glass) 0.42f else 0.3f).toArgb(), clear),
            null, Shader.TileMode.CLAMP)
        lowerShade.shader = LinearGradient(frame.left, frame.top, frame.left, frame.bottom,
            intArrayOf(palette.clayShadow.copy(alpha = 0f).toArgb(),
                palette.clayShadow.copy(alpha = if (glass) .08f else if (neu) 0.12f else 0.22f).toArgb()), null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        val checkpoint = canvas.save()
        try {
            canvas.clipPath(clip)
            canvas.drawRect(frame, sheen)
            canvas.drawRect(frame, lowerShade)
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }
}
