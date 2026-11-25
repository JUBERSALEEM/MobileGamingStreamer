package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * The compact floating pill: one row, content-sized.
 *
 * ```
 * [APP ICON]  [ LIVE ]  MSGS 12  WATCHING 1.2K  TIME 24:18  (›)
 * ```
 *
 * - Left: the real launcher icon. Tapping it opens the card.
 * - The status chip: one of the six broadcast states, from the service.
 * - Three statistics: MSGS, WATCHING, TIME. Each is shown only when its value
 *   is real. An unavailable value is omitted, not shown as a placeholder.
 * - Right: the expand control, which opens the card.
 * - Tapping the pill body folds it back to the bubble.
 *
 * The row never exceeds the screen. When the content would be wider than
 * [pillWidthPx] allows, statistics are hidden in priority order (MSGS first,
 * then WATCHING, then TIME) until it fits. The chip, the icon and the expand
 * control are never hidden, so the pill can always be opened and folded.
 *
 * Gaps are start margins on each child, not spacer views. A hidden child's
 * margin is ignored by the layout, so hiding a statistic leaves no gap.
 *
 * Stop is not on the pill. It is only in the expanded card, behind the
 * two-tap confirmation.
 */
class LiveDashboardView(
    private val context: Context,
    private val metrics: LiveDashboardMetrics,
    private val onExpand: () -> Unit,
    private val onFold: () -> Unit
) {
    private val density = context.resources.displayMetrics.density

    private val iconView: View = buildAppIcon()

    private val chipView: TextView = text("", metrics.liveTextSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        gravity = Gravity.CENTER
        setPadding(dp(6f), 0, dp(6f), 0)
        minHeight = dp(18f)
        background = rounded(dp(9f), 0x40000000)
    }

    /** The statistics, in the order they are listed. Each is hidden until its value is real. */
    private val messagesView: TextView = stat()
    private val watchingView: TextView = stat()
    private val timeView: TextView = stat()

    /** The round expand target at the pill's right end. */
    private val expandView: View = ChevronView(context, metrics.primaryTextColor).apply {
        isClickable = true
        contentDescription = "Expand floating controls"
        setOnClickListener { onExpand() }
    }

    /** The pill root (add to the WindowManager). Body tap folds to the bubble. */
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(metrics.padHPx, metrics.padVPx, 0, metrics.padVPx)
        // The glass is the background drawable's own alpha. No elevation:
        // a shadow on a translucent outline reads as a grey box.
        background = capsule(metrics.surfaceColor)
        elevation = 0f
        isClickable = true
        setOnClickListener { onFold() }
        addView(iconView, LinearLayout.LayoutParams(metrics.iconPx, metrics.iconPx))
        addView(chipView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, dp(18f)))
        addView(messagesView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(watchingView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(timeView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(expandView, gapped(metrics.heightPx, metrics.heightPx))
    }

    /**
     * The pill's own width, fitted to [maxPx].
     *
     * Measured with no size constraint, so the answer is the content. If the
     * content is wider than [maxPx], statistics are hidden lowest-priority
     * first until it fits. The returned width is never more than [maxPx].
     */
    fun pillWidthPx(maxPx: Int): Int {
        for (stat in listOf(messagesView, watchingView, timeView)) {
            if (measureRow() <= maxPx) break
            stat.visibility = View.GONE
        }
        return min(measureRow(), maxPx)
    }

    private fun measureRow(): Int {
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        return root.measuredWidth
    }

    /** Debug-preview diagnostics: the measured content and which statistics are showing. */
    fun layoutReport(maxPx: Int): String {
        val content = measureRow()
        return "window=${root.width}x${root.height} content=$content maxPx=$maxPx " +
            "chip=${chipView.text} msgs=${shown(messagesView)} " +
            "watching=${shown(watchingView)} time=${shown(timeView)} " +
            "clipped=${content > maxPx}"
    }

    /** Render one state snapshot. Shows only real values; never invents one. */
    fun render(state: LiveDashboardState, nowMs: Long) {
        chipView.text = state.chipWord()
        chipView.background = rounded(dp(9f), chipColor(state))
        show(messagesView, FloatingMetrics.pillStat("MSGS", state.messages))
        show(watchingView, FloatingMetrics.pillStat("WATCHING", state.watching))
        show(timeView, FloatingMetrics.pillDuration(state.liveSinceMs, nowMs)?.let { "TIME $it" })
    }

    private fun show(view: TextView, value: String?) {
        view.text = value ?: ""
        view.visibility = if (value != null) View.VISIBLE else View.GONE
    }

    private fun shown(view: View): Boolean = view.visibility == View.VISIBLE

    private fun chipColor(state: LiveDashboardState): Int {
        val alpha = 0x40000000
        val base = when (state.chipWord()) {
            "LIVE" -> metrics.liveColor
            "ERROR" -> metrics.dangerColor
            else -> metrics.secondaryTextColor
        }
        return (base and 0x00FFFFFF) or alpha
    }

    // ---- builders -------------------------------------------------------

    /** A row child with the standard gap before it. */
    private fun gapped(width: Int, height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height).apply { marginStart = metrics.gapTightPx }

    /** The real launcher icon. Falls back to a plain round badge if it cannot load. */
    private fun buildAppIcon(): View {
        val icon = try {
            context.packageManager.getApplicationIcon(context.applicationInfo)
        } catch (_: Exception) {
            null
        }
        val view: View = if (icon != null) {
            ImageView(context).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        } else {
            View(context).apply {
                background = rounded(metrics.iconPx / 2, metrics.iconBackground)
            }
        }
        view.contentDescription = "Mobile Gaming Streamer"
        view.isClickable = true
        view.setOnClickListener { onExpand() }
        return view
    }

    private fun text(value: String, sp: Int, bold: Boolean): TextView {
        return TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            includeFontPadding = false
            // A soft shadow keeps the text legible over bright game frames
            // without an opaque backing. The text itself stays fully opaque.
            setShadowLayer(3f * density, 0f, 1f * density, 0x66000000)
        }
    }

    private fun stat(): TextView = text("", metrics.statValueSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        maxLines = 1
        visibility = View.GONE
    }

    private fun dp(value: Float): Int = Math.round(value * density)

    /** Clay capsule: fully rounded ends, translucent fill and a light-to-shade rim. */
    private fun capsule(color: Int): ClayCapsuleDrawable = ClayCapsuleDrawable(
        fillColor = color,
        rimLight = metrics.rimLightColor,
        rimShade = metrics.rimShadeColor,
        rimPx = metrics.hairlinePx.toFloat(),
        cornerPx = metrics.heightPx / 2f
    )

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius.toFloat()
        setColor(color)
    }

    /** A small down-chevron, drawn so it needs no icon asset. */
    private class ChevronView(context: Context, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = context.resources.displayMetrics.density * 2f
            this.color = color
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val s = min(width, height) * 0.16f
            canvas.drawLine(cx - s, cy - s / 2f, cx, cy + s / 2f, paint)
            canvas.drawLine(cx, cy + s / 2f, cx + s, cy - s / 2f, paint)
        }
    }
}
