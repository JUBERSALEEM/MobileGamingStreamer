package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.TextView
import android.view.accessibility.AccessibilityNodeInfo

/**
 * iOS-style pill switch, drawn on a Canvas: a rounded track and a round knob
 * that slides between the ends.
 *
 * The caller owns the state. A tap flips the switch and reports the new value
 * through [onCheckedChange]; the caller then calls [setChecked] with the real
 * state, and the real state always wins. Accessibility reports it as a
 * checkable control with its checked state.
 */
class PillSwitchView(
    context: Context,
    private var onColor: Int,
    private var offColor: Int,
    private var knobOnColor: Int,
    private var knobOffColor: Int,
    private var rimColor: Int,
    private val widthPx: Int,
    private val heightPx: Int
) : View(context) {

    var isOn: Boolean = false
        private set

    var onCheckedChange: ((Boolean) -> Unit)? = null

    /** Optional text beside the switch that shows "ON" or "OFF" for the real state. */
    var stateLabel: TextView? = null
        set(value) {
            field = value
            refreshStateLabel()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    private val trackRect = RectF()
    private val rimRect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            val next = !isOn
            setChecked(next)
            onCheckedChange?.invoke(next)
        }
    }

    /** Repaint only; never calls onCheckedChange or changes mute state. */
    fun applyTheme(p: com.jubersaleem.mobilegamingstreamer.MgsPalette) {
        onColor = argbOf(p.primary)
        offColor = argbOf(p.inset)
        knobOnColor = argbOf(p.onPrimary)
        knobOffColor = argbOf(p.text)
        rimColor = argbOf(p.edge)
        invalidate()
    }

    fun setChecked(on: Boolean) {
        if (on == isOn) return
        isOn = on
        invalidate()
        refreshStateLabel()
    }

    private fun refreshStateLabel() {
        stateLabel?.text = FloatingToggles.onOffLabel(isOn)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = h / 2f
        trackRect.set(0f, 0f, w, h)
        trackPaint.color = if (isOn) onColor else offColor
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        // The rim keeps the off track visible over a dark or light backdrop.
        val inset = rimPaint.strokeWidth / 2f
        rimRect.set(inset, inset, w - inset, h - inset)
        rimPaint.color = rimColor
        canvas.drawRoundRect(rimRect, radius, radius, rimPaint)

        val pad = h * 0.14f
        val knobSize = h - 2 * pad
        val knobCx = if (isOn) w - pad - knobSize / 2f else pad + knobSize / 2f
        knobPaint.color = if (isOn) knobOnColor else knobOffColor
        canvas.drawCircle(knobCx, h / 2f, knobSize / 2f, knobPaint)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        info.isChecked = isOn
    }
}
