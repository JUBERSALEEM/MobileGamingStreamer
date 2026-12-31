package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * The normal floating state: a genuinely transparent smoked-glass HUD capsule.
 *
 * ```
 * [● LIVE]  [eye 1.2K] [play 56.8K] [chat 9] [clock 01:05]  [expand]
 * ```
 *
 * Six elements in ONE horizontal row, driven by [FloatingPillLayout]. The app
 * icon and LIKES were removed from the HUD so the capsule is slim and ~41% of
 * the game shows through the glass. Every metric uses the shared vector icon
 * language ([OverlayIcons]) instead of tiny Unicode caption glyphs, while its
 * contentDescription carries the full label for accessibility.
 *
 * - Status is a single line; ASI detail belongs to the card's CONTROL tab.
 * - The expand button is the only action on the pill (44dp touch target);
 *   tapping the glass body folds back to the bubble. STOP is never on the pill.
 * - Width is content-measured, capped to the display, and NEVER permanently
 *   shrinks cell layout params — value auto-sizing handles narrow screens and
 *   recovers cleanly on rotation.
 */
class LiveDashboardView(
    private val context: Context,
    private val metrics: LiveDashboardMetrics,
    private val onExpand: () -> Unit,
    private val onFold: () -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private val studioTypography = OverlayTypography(context)

    private val statusDot = OverlayIconView(context, OverlayIcon.LIVE_DOT, metrics.liveColor, 10f)
    private val statusView: TextView = text("", metrics.liveTextSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        gravity = Gravity.CENTER
        maxLines = 1
        maxWidth = dp(96f)
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(5f), 0, dp(6f), 0)
        includeFontPadding = false
    }
    private val statusChip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6f), dp(4f), dp(2f), dp(4f))
        background = rounded(dp(12f), 0x26FFFFFF)
        addView(statusDot)
        addView(statusView)
    }

    private val watchingValue = valueText()
    private val viewsValue = valueText()
    private val msgsValue = valueText()
    private val timeValue = valueText()

    private val watchingCell = metricCell("Watching", OverlayIcon.EYE, watchingValue)
    private val viewsCell = metricCell("Views", OverlayIcon.PLAY, viewsValue)
    private val msgsCell = metricCell("Messages", OverlayIcon.CHAT, msgsValue)
    private val timeCell = metricCell("Live duration", OverlayIcon.CLOCK, timeValue)

    /** The one affordance on the right: opens the compact tabbed card. */
    private val expandView = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = "Expand floating controls"
        background = FloatingGlassDrawable(
            fillColor = 0x22FFFFFF,
            rimLight = metrics.rimLightColor,
            rimShade = metrics.rimShadeColor,
            density = density,
            cornerDp = 20f
        )
        addView(OverlayIconView(context, OverlayIcon.CHEVRON_DOWN, metrics.primaryTextColor, 18f))
        setOnClickListener { onExpand() }
        layoutParams = gapped(dp(40f), dp(40f))
    }

    /** The pill root (add to the WindowManager). Body tap folds to the bubble. */
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(metrics.padHPx, metrics.padVPx, metrics.padVPx, metrics.padVPx)
        background = FloatingGlassDrawable(
            fillColor = metrics.surfaceColor,
            rimLight = metrics.rimLightColor,
            rimShade = metrics.rimShadeColor,
            density = density,
            cornerDp = metrics.heightPx / density / 2f
        )
        elevation = 0f
        isClickable = true
        setOnClickListener { onFold() }
        addView(statusChip, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(watchingCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(viewsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(msgsCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(timeCell, gapped(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(expandView)
    }

    /** Content-measured width, capped to [maxPx]; never mutates cell layout params. */
    fun pillWidthPx(maxPx: Int): Int = min(measureRow(), maxPx)

    private fun measureRow(): Int {
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        return root.measuredWidth
    }

    /** Debug-preview and log diagnostics: measured row and all five values. */
    fun layoutReport(maxPx: Int): String {
        val content = measureRow()
        return "window=${root.width}x${root.height} content=$content maxPx=$maxPx " +
            "status=${statusView.text} watching=${watchingValue.text} views=${viewsValue.text} " +
            "msgs=${msgsValue.text} time=${timeValue.text} clipped=${content > maxPx}"
    }

    private var lastStatusText: String? = null
    private var lastStatusDesc: String? = null
    private var lastStatusWord: Int = -1
    private var lastWatching: String? = null
    private var lastViews: String? = null
    private var lastMsgs: String? = null
    private var lastTime: String? = null

    fun render(state: LiveDashboardState, nowMs: Long) {
        for (item in FloatingPillLayout.items(state, nowMs)) {
            when (item.element) {
                PillElement.STATUS -> {
                    val text = item.value
                    if (text != lastStatusText) {
                        statusView.text = text
                        lastStatusText = text
                    }
                    val asi = state.asiSummary.takeIf { it.isNotBlank() }
                    val desc = text + asi?.let { ". ASI: $it. Codec output is local, not receiver playback." }.orEmpty()
                    if (desc != lastStatusDesc) {
                        statusChip.contentDescription = desc
                        lastStatusDesc = desc
                    }
                    val word = state.chipWord()
                    val chip = word.hashCode()
                    if (chip != lastStatusWord) {
                        lastStatusWord = chip
                        val accent = when (word) {
                            "LIVE" -> metrics.liveColor
                            "ERROR" -> metrics.dangerColor
                            else -> metrics.primaryTextColor
                        }
                        statusView.setTextColor(accent)
                        statusDot.setColor(accent)
                        statusChip.background = rounded(dp(12f), (accent and 0x00FFFFFF) or 0x30)
                    }
                }
                PillElement.WATCHING -> if (lastWatching != item.value) { lastWatching = item.value; watchingValue.text = item.value }
                PillElement.VIEWS -> if (lastViews != item.value) { lastViews = item.value; viewsValue.text = item.value }
                PillElement.MSGS -> if (lastMsgs != item.value) { lastMsgs = item.value; msgsValue.text = item.value }
                PillElement.TIME -> if (lastTime != item.value) { lastTime = item.value; timeValue.text = item.value }
                PillElement.EXPAND -> Unit
            }
        }
    }

    private fun gapped(width: Int, height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height).apply { marginStart = metrics.gapTightPx }

    /** One metric: vector icon + opaque value, with the full label for a11y. */
    private fun metricCell(caption: String, icon: OverlayIcon, value: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(metrics.statPadHPx, 0, metrics.statPadHPx, 0)
            contentDescription = caption
            addView(OverlayIconView(context, icon, metrics.secondaryTextColor, 13f))
            addView(value, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4f) })
        }

    private fun valueText(): TextView = text(LiveDashboardState.UNAVAILABLE, metrics.statValueSp, bold = true).apply {
        setTextColor(metrics.primaryTextColor)
        maxLines = 1
        gravity = Gravity.CENTER
        setAutoSizeTextTypeUniformWithConfiguration(9, metrics.statValueSp, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    private fun text(value: String, sp: Int, bold: Boolean): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat())
        typeface = if (bold) studioTypography.bold else studioTypography.regular
        includeFontPadding = false
        setShadowLayer(3f * density, 0f, 1f * density, 0x88000000.toInt())
    }

    private fun dp(value: Float): Int = Math.round(value * density)

    private fun rounded(radius: Int, color: Int) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadius = radius.toFloat()
        setColor(color)
    }
}
