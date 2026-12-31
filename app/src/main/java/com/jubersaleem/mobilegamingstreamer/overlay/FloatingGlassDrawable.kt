package com.jubersaleem.mobilegamingstreamer.overlay

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Translucent smoked-glass surface for the floating HUD. The fill carries the
 * transparency (the game stays visible behind it) while text and vector icons
 * remain fully opaque with a subtle shadow for contrast over any frame.
 *
 * A vertical light-to-shade hairline rim gives the pill/card depth without an
 * opaque bevel. Shaders are rebuilt only on bounds changes.
 */
internal class FloatingGlassDrawable(
    fillColor: Int,
    private val rimLight: Int,
    private val rimShade: Int,
    density: Float,
    cornerDp: Float
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val cornerPx = cornerDp * density
    private val fillRect = RectF()
    private val rimRect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        fillRect.set(bounds)
        val inset = rimPaint.strokeWidth / 2f
        rimRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        rimPaint.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(),
            rimLight, rimShade, Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, bounds.top + bounds.height() * 0.45f,
            (rimLight and 0x00FFFFFF) or 0x20000000, 0x00000000, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val radius = minOf(cornerPx, fillRect.height() / 2f)
        canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
        val sheenRadius = minOf(radius, rimRect.height() / 2f)
        canvas.drawRoundRect(rimRect, sheenRadius, sheenRadius, sheenPaint)
        canvas.drawRoundRect(rimRect, sheenRadius, sheenRadius, rimPaint)
    }

    // Transparency belongs to fillColor only; never fade text or icons.
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
