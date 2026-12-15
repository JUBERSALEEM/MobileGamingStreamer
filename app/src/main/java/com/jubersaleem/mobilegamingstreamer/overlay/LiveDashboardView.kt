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
 * The normal floating pill: exactly seven elements in ONE horizontal row.
 *
 * ```
 * [APP ICON] [STATUS] WATCHING VIEWS MSGS TIME [expand]
 * ```
 *
 * - The element order and the values come from [FloatingPillLayout]. This view
 *   renders that list and decides nothing itself.
 * - Every element is always added and visible. No element is hidden to make the
 *   row fit, and an unavailable value shows "—".
 * - Each metric is a caption above its value, inside one row cell. The row
 *   therefore stays one line high and keeps every metric on screen.
 * - The window is content-sized (see [pillWidthPx]), capped at the screen, so a
 *   wide row can never run off an edge. Only the window width changes; the
 *   row is never wrapped and never scrolled.
 * - The expand control opens the card. Tapping the pill body folds it to the
 *   bubble. Stop is not on the pill; it is only in the card, behind two taps.
 */
class LiveDashboardView(
    private val context: Context,
    private val metrics: LiveDashboardMetrics,
    private val onExpand: () -> Unit,
    private val onFold: () -> Unit
) {
    // Must precede statusView/text() initialization; even a lazy delegate is null
    // until its own property initializer has run.
    private val studioTypography = OverlayTypography(context)
    private val density = context.resources.displayMetrics.density

    private val iconView: View = buildAppIcon()

    private val statusView: TextView = text("", metrics.liveTextSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        gravity = Gravity.CENTER
        setPadding(dp(6f), 0, dp(6f), 0)
        minHeight = dp(18f)
        maxLines = 2
        maxWidth = dp(150f)
        ellipsize = android.text.TextUtils.TruncateAt.END
        background = rounded(dp(9f), 0x40000000)
    }

    private val watchingValue: TextView = valueText()
    private val likesValue: TextView = valueText()
    private val viewsValue: TextView = valueText()
    private val msgsValue: TextView = valueText()
    private val timeValue: TextView = valueText()

    private val watchingCell: LinearLayout = metricCell("WATCHING", watchingValue)
    private val likesCell: LinearLayout = metricCell("LIKES", likesValue)
    private val viewsCell: LinearLayout = metricCell("VIEWS", viewsValue)
    private val msgsCell: LinearLayout = metricCell("MSGS", msgsValue)
    private val timeCell: LinearLayout = metricCell("TIME", timeValue)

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
        background = ClayCapsuleDrawable(metrics.surfaceColor, metrics.rimLightColor, metrics.rimShadeColor, density, 24f * density)
        elevation = 0f
        isClickable = true
        setOnClickListener { onFold() }
        addView(iconView, LinearLayout.LayoutParams(metrics.iconPx, metrics.iconPx))
        addView(statusView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(watchingCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(likesCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(viewsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(msgsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(timeCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(expandView, gapped(metrics.heightPx, metrics.heightPx))
    }

    /**
     * The pill's own width, capped at [maxPx]. Nothing is removed to fit. The
     * content is measured without a size constraint, so the answer is the full
     * row. If that is wider than [maxPx], the window is capped and
     * [layoutReport] records `clipped=true` so the overflow is never silent.
     */
    private var constrainedWidth: Int? = null
    fun pillWidthPx(maxPx: Int): Int {
        val measured=measureRow()
        if(measured>maxPx) {
            constrainedWidth=maxPx
            listOf(watchingCell,likesCell,viewsCell,msgsCell,timeCell).forEach {
                it.layoutParams=LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f)
                it.setPadding(0,0,0,0)
            }
            listOf(watchingValue,likesValue,viewsValue,msgsValue,timeValue).forEach {
                it.setAutoSizeTextTypeUniformWithConfiguration(8,metrics.statValueSp.coerceAtLeast(8),1,TypedValue.COMPLEX_UNIT_SP)
                it.ellipsize=android.text.TextUtils.TruncateAt.END
                it.layoutParams=LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f)
            }
            statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP,metrics.liveTextSp.toFloat())
        }
        return min(constrainedWidth?:measured,maxPx)
    }

    private fun measureRow(): Int {
        root.measure(constrainedWidth?.let { View.MeasureSpec.makeMeasureSpec(it,View.MeasureSpec.EXACTLY) }
            ?: View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        return root.measuredWidth
    }

    /** Debug-preview and log diagnostics: the measured content and the eight values. */
    fun layoutReport(maxPx: Int): String {
        val content = measureRow()
        return "window=${root.width}x${root.height} content=$content maxPx=$maxPx " +
            "status=${statusView.text} watching=${watchingValue.text} likes=${likesValue.text} " +
            "views=${viewsValue.text} msgs=${msgsValue.text} time=${timeValue.text} " +
            "clipped=${content > maxPx}"
    }

    /** Per-view text guards: an identical value never invalidates the view. */
    private var lastStatusText: String? = null
    private var lastStatusDesc: String? = null
    private var lastStatusWord: Int = -1
    private var lastWatching: String? = null
    private var lastLikes: String? = null
    private var lastViews: String? = null
    private var lastMsgs: String? = null
    private var lastTime: String? = null

    /** Render one state snapshot; identical texts are never re-assigned. */
    fun render(state: LiveDashboardState, nowMs: Long) {
        for (item in FloatingPillLayout.items(state, nowMs)) {
            when (item.element) {
                PillElement.STATUS -> {
                    val asiSummary = state.asiSummary.takeIf { it.isNotBlank() }
                    val text = item.value + asiSummary?.let { "\n$it" }.orEmpty()
                    if (text != lastStatusText) {
                        statusView.text = text
                        lastStatusText = text
                    }
                    val desc = item.value + asiSummary?.let { ". ASI: $it. Codec output is local, not receiver playback." }.orEmpty()
                    if (desc != lastStatusDesc) {
                        statusView.contentDescription = desc
                        lastStatusDesc = desc
                    }
                    val chip = state.chipWord().hashCode()
                    if (chip != lastStatusWord) {
                        lastStatusWord = chip
                        statusView.setTextColor(if (state.chipWord() == "LIVE") metrics.liveColor else metrics.primaryTextColor)
                        statusView.background = rounded(dp(9f), chipColor(state))
                    }
                }
                PillElement.WATCHING -> if (lastWatching != item.value) { lastWatching = item.value; watchingValue.text = item.value }
                PillElement.LIKES -> if (lastLikes != item.value) { lastLikes = item.value; likesValue.text = item.value }
                PillElement.VIEWS -> if (lastViews != item.value) { lastViews = item.value; viewsValue.text = item.value }
                PillElement.MSGS -> if (lastMsgs != item.value) { lastMsgs = item.value; msgsValue.text = item.value }
                PillElement.TIME -> if (lastTime != item.value) { lastTime = item.value; timeValue.text = item.value }
                PillElement.APP_ICON, PillElement.EXPAND -> Unit
            }
        }
    }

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

    /** One metric: its caption above its value, in a single row cell. Always visible. */
    private fun metricCell(caption: String, value: TextView): LinearLayout {
        val captionView = text(caption, metrics.statLabelSp, bold = true).apply {
            setTextColor(metrics.secondaryTextColor)
            maxLines = 1
            gravity = Gravity.CENTER_HORIZONTAL
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(metrics.statPadHPx, 0, metrics.statPadHPx, 0)
            captionView.text = when(caption) { "WATCHING" -> "◉ "; "LIKES" -> "♡ "; "VIEWS" -> "▷ "; "MSGS" -> "▤ "; else -> "◷ " }
            captionView.contentDescription = caption
            addView(captionView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(value, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    /** A metric value. Its text is set by [render]; it starts as "—" so it is never blank. */
    private fun valueText(): TextView = text(LiveDashboardState.UNAVAILABLE, metrics.statValueSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        maxLines = 1
        gravity = Gravity.CENTER_HORIZONTAL
    }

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
            typeface = if (bold) studioTypography.bold else studioTypography.regular
            includeFontPadding = false
            // A soft shadow keeps the text legible over bright game frames
            // without an opaque backing. The text itself stays fully opaque.
            setShadowLayer(3f * density, 0f, 1f * density, 0x66000000)
        }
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
