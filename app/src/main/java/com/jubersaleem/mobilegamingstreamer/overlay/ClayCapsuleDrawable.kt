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
 * Clay capsule for the floating bar.
 *
 * The fill is translucent, so the game stays visible behind it. The rim is a
 * light top edge fading to a shade bottom edge, which gives the inflated look
 * of a ProGlass clay surface without an opaque bevel (a bevel needs an opaque
 * fill). Only the fill and the rim carry alpha. The drawable never sets an
 * alpha on the whole bar, so text and icons stay fully opaque.
 */
internal class ClayCapsuleDrawable(
    private val fillColor: Int,
    private val rimLight: Int,
    private val rimShade: Int,
    private val rimPx: Float,
    private val cornerPx: Float
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = rimPx
    }
    private val fillRect = RectF()
    private val rimRect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        fillRect.set(bounds)
        val inset = rimPx / 2f
        rimRect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        rimPaint.shader = LinearGradient(
            0f,
            bounds.top.toFloat(),
            0f,
            bounds.bottom.toFloat(),
            rimLight,
            rimShade,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val radius = minOf(cornerPx, fillRect.height() / 2f)
        canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
        if (rimPx > 0f) {
            val rimRadius = minOf(radius, rimRect.height() / 2f)
            canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint)
        }
    }

    // No whole-drawable alpha or tint: the translucency lives in the colours.
    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
