package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.min

/**
 * One consistent vector icon language for the floating HUD. Every icon is
 * stroked with the same rounded 2dp line on a 24dp grid, so the pill, the
 * segmented tabs and the pinned actions read as one professional system
 * instead of mixed Unicode glyphs.
 */
internal enum class OverlayIcon {
    LIVE_DOT,
    CHEVRON_UP,
    CHEVRON_DOWN,
    CLOSE,
    CONTROL,
    AUDIO,
    CHAT,
    SETTINGS,
    STOP,
    EYE,
    PLAY,
    CLOCK,
    REFRESH,
    HEART,
    SPEAKER,
    MIC,
    WAVE
}

/** Crisp, density-aware vector icon drawn directly on Canvas; no asset drift. */
internal class OverlayIconView(
    context: Context,
    private val icon: OverlayIcon,
    private val color: Int,
    sizeDp: Float = 20f
) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val sizePx = (sizeDp * density).toInt()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = this@OverlayIconView.color
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = this@OverlayIconView.color
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = (color and 0x00FFFFFF) or 0x40
    }

    init {
        minimumWidth = sizePx
        minimumHeight = sizePx
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setColor(color: Int) {
        stroke.color = color
        fill.color = color
        halo.color = (color and 0x00FFFFFF) or 0x40
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(
            resolveSize(sizePx, widthMeasureSpec),
            resolveSize(sizePx, heightMeasureSpec)
        )

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val s = min(width, height) / 24f
        canvas.save()
        canvas.scale(s, s, cx, cy)
        val x = cx / s
        val y = cy / s
        when (icon) {
            OverlayIcon.LIVE_DOT -> {
                canvas.drawCircle(x, y, 9f, halo)
                canvas.drawCircle(x, y, 4f, fill)
            }
            OverlayIcon.CHEVRON_UP -> {
                val p = Path().apply {
                    moveTo(x - 6f, y + 3f); lineTo(x, y - 3f); lineTo(x + 6f, y + 3f)
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.CHEVRON_DOWN -> {
                val p = Path().apply {
                    moveTo(x - 6f, y - 3f); lineTo(x, y + 3f); lineTo(x + 6f, y - 3f)
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.CLOSE -> {
                canvas.drawLine(x - 5f, y - 5f, x + 5f, y + 5f, stroke)
                canvas.drawLine(x + 5f, y - 5f, x - 5f, y + 5f, stroke)
            }
            OverlayIcon.CONTROL -> {
                canvas.drawLine(x - 8f, y - 5f, x + 8f, y - 5f, stroke)
                canvas.drawLine(x - 8f, y + 5f, x + 8f, y + 5f, stroke)
                canvas.drawCircle(x - 3f, y - 5f, 2.6f, fill)
                canvas.drawCircle(x + 4f, y + 5f, 2.6f, fill)
            }
            OverlayIcon.AUDIO -> {
                val p = Path().apply {
                    moveTo(x - 8f, y - 3.5f); lineTo(x - 4f, y - 3.5f)
                    lineTo(x + 1f, y - 8f); lineTo(x + 1f, y + 8f)
                    lineTo(x - 4f, y + 3.5f); lineTo(x - 8f, y + 3.5f)
                    close()
                }
                canvas.drawPath(p, stroke)
                canvas.drawLine(x + 4.5f, y - 3f, x + 4.5f, y + 3f, stroke)
                canvas.drawLine(x + 7.5f, y - 6f, x + 7.5f, y + 6f, stroke)
            }
            OverlayIcon.CHAT -> {
                val p = Path().apply {
                    moveTo(x - 8f, y - 6f); lineTo(x + 8f, y - 6f)
                    lineTo(x + 8f, y + 4f); lineTo(x + 1f, y + 4f)
                    lineTo(x - 3f, y + 8f); lineTo(x - 3f, y + 4f)
                    lineTo(x - 8f, y + 4f); close()
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.SETTINGS -> {
                canvas.drawCircle(x, y, 3f, stroke)
                for (i in 0..3) {
                    val angle = i * Math.PI.toFloat() / 2f
                    val dx = kotlin.math.cos(angle)
                    val dy = kotlin.math.sin(angle)
                    canvas.drawLine(x + dx * 5.5f, y + dy * 5.5f, x + dx * 9f, y + dy * 9f, stroke)
                }
            }
            OverlayIcon.STOP -> {
                val r = 6f
                canvas.drawRoundRect(RectF(x - r, y - r, x + r, y + r), 3f, 3f, fill)
            }
            OverlayIcon.EYE -> {
                val p = Path().apply {
                    moveTo(x - 9f, y); quadTo(x, y - 7f, x + 9f, y)
                    quadTo(x, y + 7f, x - 9f, y)
                }
                canvas.drawPath(p, stroke)
                canvas.drawCircle(x, y, 2.6f, fill)
            }
            OverlayIcon.PLAY -> {
                val p = Path().apply {
                    moveTo(x - 5f, y - 7f); lineTo(x + 7f, y); lineTo(x - 5f, y + 7f); close()
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.CLOCK -> {
                canvas.drawCircle(x, y, 8f, stroke)
                canvas.drawLine(x, y - 4.5f, x, y, stroke)
                canvas.drawLine(x, y, x + 3.5f, y + 2f, stroke)
            }
            OverlayIcon.REFRESH -> {
                canvas.drawArc(x - 7f, y - 7f, x + 7f, y + 7f, -40f, 280f, false, stroke)
                val p = Path().apply {
                    moveTo(x + 7f, y - 4f); lineTo(x + 7f, y + 1f); lineTo(x + 2f, y + 1f)
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.HEART -> {
                val p = Path().apply {
                    moveTo(x, y + 7f)
                    cubicTo(x - 10f, y + 1f, x - 8f, y - 8f, x, y - 3f)
                    cubicTo(x + 8f, y - 8f, x + 10f, y + 1f, x, y + 7f)
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.SPEAKER -> {
                val p = Path().apply {
                    moveTo(x - 8f, y - 3.5f); lineTo(x - 4f, y - 3.5f)
                    lineTo(x + 1f, y - 8f); lineTo(x + 1f, y + 8f)
                    lineTo(x - 4f, y + 3.5f); lineTo(x - 8f, y + 3.5f)
                    close()
                }
                canvas.drawPath(p, stroke)
            }
            OverlayIcon.MIC -> {
                canvas.drawRoundRect(RectF(x - 3f, y - 9f, x + 3f, y + 3f), 3f, 3f, stroke)
                canvas.drawArc(x - 6f, y - 4f, x + 6f, y + 8f, 0f, 180f, false, stroke)
                canvas.drawLine(x, y + 8f, x, y + 10f, stroke)
                canvas.drawLine(x - 4f, y + 10f, x + 4f, y + 10f, stroke)
            }
            OverlayIcon.WAVE -> {
                canvas.drawArc(x - 9f, y - 9f, x + 9f, y + 9f, 220f, 100f, false, stroke)
                canvas.drawArc(x - 5f, y - 5f, x + 5f, y + 5f, 220f, 100f, false, stroke)
                canvas.drawCircle(x, y + 3f, 1.6f, fill)
            }
        }
        canvas.restore()
    }
}

/** A 44dp touch target with a 20dp vector glyph inside a translucent glass circle. */
internal fun Context.overlayIconButton(
    icon: OverlayIcon,
    color: Int,
    surface: Int,
    rimLight: Int,
    rimShade: Int,
    description: String,
    sizeDp: Float = 44f
): LinearLayout {
    val density = resources.displayMetrics.density
    val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, sizeDp, resources.displayMetrics).toInt()
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = description
        background = FloatingGlassDrawable(surface, rimLight, rimShade, density, size / 2f)
        addView(OverlayIconView(this@overlayIconButton, icon, color, 20f))
        layoutParams = LinearLayout.LayoutParams(size, size)
    }
}
