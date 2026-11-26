package com.jubersaleem.mobilegamingstreamer.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

/**
 * Layered 3D claymorphic pill, drawn from the shared HUD design pack.
 *
 * The layer stack (drawn back to front, matching the reference pack's
 * `<layer-list>`):
 *
 * 1. **outer drop shadow** — a translucent dark shape that peeks out below;
 * 2. **dark bottom bevel** — the deep clay edge that shows under the body;
 * 3. **soft top highlight** — a translucent white band above the body, the
 *    "inner top-left highlight bevel";
 * 4. **gradient body** — light at the top fading to the deep shade at the
 *    bottom (the pack's 315° linear gradient), optionally with a middle
 *    stop for the three-stop brand badge;
 * 5. **translucent specular rim** — the thin light stroke on the body.
 *
 * Bands scale with [bandPx] (one dp unit from the caller), so the same
 * drawable serves the 42dp dense pill, the 50dp pill, and the round badges.
 * The shape is fully rounded: pass a corner of half the height (or more —
 * the radius is clamped to the bounds) for stadium pills and circles alike.
 * Only the fills carry alpha; text drawn over the body stays fully opaque.
 */
internal class Clay3DDrawable(
    /** Gradient start (light clay, top). */
    private val gradientStart: Int,
    /** Optional middle stop (brand badges use three stops). */
    private val gradientMid: Int?,
    /** Gradient end (deep clay, bottom). */
    private val gradientEnd: Int,
    /** Corner radius in px; clamped to half the bounds height. */
    private val cornerPx: Float,
    /** One dp in px; every bevel band is a fraction of this. */
    private val bandPx: Float,
    /** Specular rim colour (translucent white in the pack). */
    private val rimColor: Int = SPECULAR_RIM,
    /** Top bevel colour (translucent white in the pack). */
    private val bevelLight: Int = SPECULAR_BEVEL,
    /** Outer shadow colour (translucent black). */
    private val shadowColor: Int = AMBIENT_SHADOW
) : Drawable() {

    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, bandPx * 0.4f)
    }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val radius = min(cornerPx, min(b.width(), b.height()) / 2f)
        val bodyInsetX = bandPx * 0.4f
        val bodyInsetTop = bandPx * 0.75f
        val bodyInsetBottom = bandPx * 1.25f

        // 1. Drop shadow: starts lower, so it shows only below the body.
        rect.set(
            b.left.toFloat(),
            b.top + bandPx * 0.8f,
            b.right.toFloat(),
            b.bottom.toFloat()
        )
        shapePaint.shader = null
        shapePaint.color = shadowColor
        canvas.drawRoundRect(rect, radius, radius, shapePaint)

        // 2. Dark bottom bevel: covers everything except a bottom sliver.
        rect.set(
            b.left.toFloat(),
            b.top.toFloat(),
            b.right.toFloat(),
            b.bottom - bandPx * 0.5f
        )
        shapePaint.color = darker(gradientEnd)
        canvas.drawRoundRect(rect, radius, radius, shapePaint)

        // 3. Top highlight bevel: overpaints the dark except the bottom band.
        rect.set(
            b.left.toFloat(),
            b.top.toFloat(),
            b.right.toFloat(),
            b.bottom - bandPx * 1.6f
        )
        shapePaint.color = bevelLight
        canvas.drawRoundRect(rect, radius, radius, shapePaint)

        // 4. Gradient body: light top → deep bottom, with the optional
        //    middle stop for three-stop brand badges.
        rect.set(
            b.left + bodyInsetX,
            b.top + bodyInsetTop,
            b.right - bodyInsetX,
            b.bottom - bodyInsetBottom
        )
        val mid = gradientMid
        shapePaint.shader = if (mid != null) {
            LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                intArrayOf(gradientStart, mid, gradientEnd),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(0f, rect.top, 0f, rect.bottom, gradientStart, gradientEnd, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, radius, radius, shapePaint)

        // 5. Specular rim on the body.
        if (rimColor != 0) {
            rimPaint.color = rimColor
            rect.inset(rimPaint.strokeWidth / 2f, rimPaint.strokeWidth / 2f)
            canvas.drawRoundRect(rect, radius, radius, rimPaint)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    /** The bevel is the gradient end pulled toward black — one blend, no palette coupling. */
    private fun darker(color: Int): Int {
        val f = 0.62f
        val r = (Color.red(color) * f).toInt()
        val g = (Color.green(color) * f).toInt()
        val b = (Color.blue(color) * f).toInt()
        return Color.argb(0xFF, r, g, b)
    }

    companion object {
        /** Pack rim stroke: #38FFFFFF-ish specular light. */
        const val SPECULAR_RIM = 0x40FFFFFF

        /** Pack top bevel: a soft white sheen. */
        const val SPECULAR_BEVEL = 0x59FFFFFF

        /** Outer ambient shadow under every pill. */
        const val AMBIENT_SHADOW = 0x40000000
    }
}
