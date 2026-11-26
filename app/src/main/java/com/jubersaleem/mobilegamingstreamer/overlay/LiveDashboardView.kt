package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * The normal floating pill: exactly eight elements in ONE horizontal row.
 *
 * ```
 * [APP ICON] [STATUS] WATCHING VIEWS MSGS TIME [expand]
 * ```
 *
 * Styling follows the shared 3D claymorphic HUD pack: the row itself is
 * transparent, and EVERY element is its own opaque clay pill — the app icon
 * a rose-red 3D clay circle, the status chip and each metric a dark slate
 * 3D stadium pill, and the expand control a small round clay button. The
 * pills are opaque so the values stay readable over any game frame.
 *
 * - The element order and the values come from [FloatingPillLayout]. This view
 *   renders that list and decides nothing itself.
 * - Every element is always added and visible. No element is hidden to make the
 *   row fit, and an unavailable value shows "—".
 * - Each metric is a caption above its value, inside its pill. The row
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
    private val density = context.resources.displayMetrics.density

    private val iconView: View = buildAppIcon()

    private val statusView: TextView = text("", metrics.liveTextSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        gravity = Gravity.CENTER
        setPadding(dp(7f), 0, dp(7f), 0)
        minHeight = dp(20f)
        maxLines = 1
        // Pack design: the status is its own opaque clay stadium pill; the
        // TEXT carries the state colour (render).
        background = statPill()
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
        background = statPill()
    }

    /** The pill root (add to the WindowManager). Body tap folds to the bubble. */
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(metrics.padHPx, metrics.padVPx, 0, metrics.padVPx)
        // Pack design: the row is transparent — every element carries its own
        // opaque 3D clay pill, and the gaps breathe between them. No elevation:
        // each pill draws its own shadow layer.
        background = null
        isClickable = true
        setOnClickListener { onFold() }
        addView(iconView, LinearLayout.LayoutParams(metrics.iconPx, metrics.iconPx))
        addView(statusView, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, metrics.heightPx - metrics.padVPx * 2))
        addView(watchingCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(likesCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(viewsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(msgsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(timeCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // A wider expand target: easier to hit while gaming (device ask).
        addView(expandView, gapped(metrics.iconPx + dp(14f), metrics.iconPx + dp(8f)))
    }

    /**
     * The pill's own width, capped at [maxPx]. Nothing is removed to fit. The
     * content is measured without a size constraint, so the answer is the full
     * row. If that is wider than [maxPx], the window is capped and
     * [layoutReport] records `clipped=true` so the overflow is never silent.
     */
    fun pillWidthPx(maxPx: Int): Int = min(measureRow(), maxPx)

    /**
     * The row's UNCAPPED width: what all eight elements actually need. The
     * service compares this against the usable screen width to decide whether
     * the dense metric set must take over (see [LiveDashboardMetrics]
     * `.forDensityDense`), so the overflow is fixed by shrinking the chrome —
     * never by hiding an element.
     */
    fun contentWidthPx(): Int = measureRow()

    private fun measureRow(): Int {
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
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

    /** Render one state snapshot. Every element is set; unavailable values read "—". */
    fun render(state: LiveDashboardState, nowMs: Long) {
        for (item in FloatingPillLayout.items(state, nowMs)) {
            when (item.element) {
                PillElement.STATUS -> {
                    statusView.text = item.value
                    statusView.setTextColor(statusColor(state))
                }
                PillElement.WATCHING -> watchingValue.text = item.value
                PillElement.LIKES -> likesValue.text = item.value
                PillElement.VIEWS -> viewsValue.text = item.value
                PillElement.MSGS -> msgsValue.text = item.value
                PillElement.TIME -> timeValue.text = item.value
                PillElement.APP_ICON, PillElement.EXPAND -> Unit
            }
        }
    }

    /** The status word's colour on its slate pill: LIVE/ERROR carry their semantic colour. */
    private fun statusColor(state: LiveDashboardState): Int = when (state.chipWord()) {
        "LIVE" -> metrics.liveColor
        "ERROR" -> metrics.dangerColor
        else -> metrics.primaryTextColor
    }

    // ---- builders -------------------------------------------------------

    /** A row child with the standard gap before it. */
    private fun gapped(width: Int, height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height).apply { marginStart = metrics.gapTightPx }

    /**
     * One metric: its caption above its value, inside its OWN opaque clay
     * stadium pill (the HUD pack's per-stat pill). Always visible.
     */
    private fun metricCell(caption: String, value: TextView): LinearLayout {
        val captionView = text(caption, metrics.statLabelSp, bold = true).apply {
            setTextColor(metrics.secondaryTextColor)
            maxLines = 1
            gravity = Gravity.CENTER_HORIZONTAL
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            // Horizontal padding is the pack's per-pill padding (8dp on the
            // normal pill, scaled down for the dense stage); vertical air
            // keeps the caption/value pair off the bevel bands.
            setPadding(metrics.statPadHPx, dp(3f), metrics.statPadHPx, dp(3f))
            background = statPill()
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

    /**
     * The launcher icon on the pack's rose-red 3D clay circle. Falls back to
     * the bare rose badge if the icon cannot load.
     */
    private fun buildAppIcon(): View {
        val icon = try {
            context.packageManager.getApplicationIcon(context.applicationInfo)
        } catch (_: Exception) {
            null
        }
        val inset = if (metrics.heightPx >= dp(48f)) dp(4f) else dp(3f)
        return FrameLayout(context).apply {
            background = iconPill()
            setPadding(inset, inset, inset, inset)
            if (icon != null) {
                addView(
                    ImageView(context).apply {
                        setImageDrawable(icon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            contentDescription = "Mobile Gaming Streamer"
            isClickable = true
            setOnClickListener { onExpand() }
        }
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

    private fun dp(value: Float): Int = Math.round(value * density)

    /**
     * The pack's dark-slate 3D clay stadium pill (status chip, per-stat
     * pills, expand button). Opaque, with the light-to-shade bevel stack.
     */
    private fun statPill(): Clay3DDrawable = Clay3DDrawable(
        gradientStart = metrics.statPillTopColor,
        gradientMid = null,
        gradientEnd = metrics.statPillBottomColor,
        cornerPx = metrics.heightPx.toFloat(),
        bandPx = dp(2f).toFloat()
    )

    /** The pack's rose-red 3D clay circle behind the app icon. */
    private fun iconPill(): Clay3DDrawable = Clay3DDrawable(
        gradientStart = metrics.iconPillTopColor,
        gradientMid = metrics.iconPillMidColor,
        gradientEnd = metrics.iconPillBottomColor,
        cornerPx = metrics.heightPx.toFloat(),
        bandPx = dp(2f).toFloat(),
        rimColor = 0x73FFFFFF
    )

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
