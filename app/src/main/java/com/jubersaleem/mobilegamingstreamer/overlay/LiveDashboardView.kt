package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil

/**
 * Part D: the single-row floating live dashboard.
 *
 * One continuous horizontal pill, exactly as specified:
 *
 * ```
 * (icon) [LIVE · title · channel · started] | MSGS WATCHING VIEWS TIME | (controls)
 * ```
 *
 * Layout discipline (pinned by [LiveDashboardLayoutTest]):
 * - a SINGLE row: every child is a direct child of one horizontal
 *   [LinearLayout], so nothing can wrap onto a second line;
 * - no cards: statistics are plain text columns separated by hairlines,
 *   never boxed;
 * - sizes are asked for through [LiveDashboardMetrics] so the row can
 *   shrink (compact mode) instead of overflowing a narrow screen.
 *
 * The view renders a [LiveDashboardState] and computes nothing: every
 * number and every honesty rule lives in the pure model, which is
 * unit-tested without Android.
 */
class LiveDashboardView(
    private val context: Context,
    private val metrics: LiveDashboardMetrics,
    private val onTap: () -> Unit,
    private val onStop: () -> Unit,
    private val onChat: () -> Unit,
    private val onSettings: () -> Unit,
    private val onIconTap: () -> Unit = onSettings
) {
    /** The pill root (add to the WindowManager). */
    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(metrics.padHPx, metrics.padVPx, metrics.padHPx, metrics.padVPx)
        // The glass is the background drawable's own alpha. No elevation:
        // a shadow on a translucent outline reads as a grey box, and the
        // hairline stroke already defines the edge.
        background = capsule(metrics.surfaceColor)
        elevation = 0f
        isClickable = true
        setOnClickListener { onTap() }
    }

    private val liveDot: View = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(metrics.liveColor)
        }
    }
    private val liveLabel = text(context, "LIVE", metrics.liveTextSp, bold = true)
        .apply { setTextColor(metrics.primaryTextColor) }
    private val titleLabel = text(context, "", metrics.titleSp, bold = true)
        .apply {
            setTextColor(metrics.primaryTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    private val subLabel = text(context, "", metrics.subSp, bold = false)
        .apply {
            setTextColor(metrics.secondaryTextColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private val messagesValue = statValue(context)
    private val watchingValue = statValue(context)
    private val viewsValue = statValue(context)
    private val timeValue = statValue(context)

    private val stopButton = controlButton(context, "STOP", metrics.primaryTextColor, onStop)
    private val chatButton = controlButton(context, "CHAT", metrics.secondaryTextColor, onChat)
    private val settingsButton = controlButton(context, "⋮", metrics.secondaryTextColor, onSettings)

    /** Vertical hairline between sections. */
    private fun separator(): View = View(context).apply {
        background = GradientDrawable().apply { setColor(metrics.separatorColor) }
    }

    /** The one flexible child: it gives up width first. */
    private var infoColumn: View? = null

    init {
        // ---- 1. app icon (tap opens the expanded dashboard) -------------
        val iconView = buildAppIcon(context)
        iconView.isClickable = true
        iconView.setOnClickListener { onIconTap() }
        root.addView(iconView, fixed(metrics.iconPx))
        root.addView(space(metrics.gapTightPx))
        // ---- 2. LIVE indicator ------------------------------------------
        val liveBlock = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(liveDot, fixed(metrics.liveDotPx).also { it.gravity = Gravity.CENTER })
            addView(liveLabel)
        }
        root.addView(liveBlock)
        root.addView(space(metrics.gapPx))
        // ---- 3/4/5. title + channel + started (flexible) ---------------
        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleLabel)
            addView(subLabel)
        }
        infoColumn = info
        root.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(space(metrics.gapPx))
        // A stream-preview thumbnail used to sit here. It never showed a
        // real frame on the overlay path (the honest placeholder was the
        // only state ever rendered), it made the pill look like a media
        // widget rather than a control surface, and it stole the width the
        // STOP / CHAT / settings buttons needed to stay readable. Removed;
        // the freed width goes to the controls below.
        // ---- 7. separator -----------------------------------------------
        root.addView(space(metrics.gapTightPx))
        root.addView(separator(), separatorParams())
        // ---- 8/9/10/11. statistics, all on the SAME row -----------------
        root.addView(statColumn(context, "MSGS", messagesValue, "9999"))
        root.addView(statColumn(context, "WATCHING", watchingValue, "99.9K"))
        root.addView(statColumn(context, "VIEWS", viewsValue, "99.9K"))
        root.addView(statColumn(context, "TIME", timeValue, "00:00:00"))
        // ---- controls ----------------------------------------------------
        // Wrap-content, sized by their text and a minimum touch target. The
        // previous fixed 24dp square cut the CHAT and STOP labels in half.
        root.addView(space(metrics.gapTightPx))
        root.addView(chatButton, controlParams())
        root.addView(settingsButton, controlParams())
        root.addView(stopButton, controlParams())
    }

    /**
     * Width this row needs, measured from the real views. The information
     * column is excluded and replaced by [infoPx], so the caller can ask
     * for the minimum and for the preferred width.
     */
    /**
     * The pill's own width: the info column at its real text width, plus the
     * other children, capped at [maxPx]. A pill sized to its content does not
     * stretch across the screen.
     */
    fun pillWidthPx(maxPx: Int): Int {
        val info = infoColumn
        val infoNatural = if (info == null) {
            0
        } else {
            info.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            info.measuredWidth
        }
        return minOf(contentWidthPx(infoNatural), maxPx)
    }

    fun contentWidthPx(infoPx: Int): Int {
        var total = root.paddingLeft + root.paddingRight
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child === infoColumn || child.visibility == View.GONE) continue
            // A fixed width (spacers, icon, live dot) is read from its
            // params: an unmeasured View reports 0, which would undercount.
            val fixedWidth = child.layoutParams?.width ?: 0
            if (fixedWidth > 0) {
                total += fixedWidth
            } else {
                child.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                total += child.measuredWidth
            }
        }
        return total + infoPx
    }

    /**
     * Debug-preview diagnostics: where the last child ends compared with the
     * window edge, and whether the info column got less than its minimum.
     * Logged only in the layout preview; it changes nothing on screen.
     */
    fun layoutReport(): String {
        val visible = (0 until root.childCount).map { root.getChildAt(it) }
            .filter { it.visibility != View.GONE }
        val last = visible.lastOrNull()
        val infoPx = infoColumn?.width ?: 0
        val minPx = OverlayBarFit.infoMinPx(context.resources.displayMetrics.density)
        val rightEdge = last?.right ?: 0
        val limit = root.width - root.paddingRight
        return "window=${root.width}x${root.height} info=$infoPx infoMin=$minPx " +
            "rightEdge=$rightEdge limit=$limit clipped=${rightEdge > limit} " +
            "infoCompressed=${infoPx < minPx}"
    }

    /** Render one state snapshot. Never invents a value. */
    fun render(state: LiveDashboardState, nowMs: Long) {
        val controls = LiveDashboardControls.of(state)
        titleLabel.text = state.title.ifBlank { "Mobile Gaming Streamer" }
        // Two lines of context only when there is something true to say.
        // Game, destination, resolution and fps ride the same line so the
        // pill stays one row without new columns (which would overflow).
        val qualityPart = when {
            state.resolution.isNotBlank() && state.fps > 0 -> "${state.resolution}${state.fps}"
            state.resolution.isNotBlank() -> state.resolution
            state.fps > 0 -> "${state.fps}fps"
            else -> null
        }
        val parts = listOfNotNull(
            state.statusLine().takeIf { it.isNotBlank() },
            state.channel.takeIf { it.isNotBlank() },
            state.game.takeIf { it.isNotBlank() },
            qualityPart,
            ("started " + LiveDashboardState.formatClock(state.startedAtMs))
                .takeIf { state.startedAtMs != null && state.startedAtMs > 0L }
        )
        subLabel.text = parts.joinToString(" · ")
        subLabel.visibility = if (subLabel.text.isNullOrBlank()) View.GONE else View.VISIBLE

        // LIVE reflects only a confirmed live claim.
        liveLabel.visibility = if (state.live) View.VISIBLE else View.GONE
        liveDot.visibility = if (state.live) View.VISIBLE else View.GONE

        messagesValue.text = LiveDashboardState.formatCount(state.messages)
        watchingValue.text = LiveDashboardState.formatCount(state.watching)
        viewsValue.text = LiveDashboardState.formatCount(state.views)
        timeValue.text = state.durationText(nowMs)

        applyAvailable(messagesValue, state.messages != null)
        applyAvailable(watchingValue, state.watching != null)
        applyAvailable(viewsValue, state.views != null)
        applyAvailable(timeValue, state.liveSinceMs != null)

        stopButton.isEnabled = controls.canStop
        stopButton.alpha = if (controls.canStop) 1f else 0.35f
        chatButton.visibility = if (controls.canOpenChat) View.VISIBLE else View.GONE
        settingsButton.visibility =
            if (controls.canOpenSettings) View.VISIBLE else View.GONE
    }

    // ---- builders -------------------------------------------------------

    /**
     * The real launcher icon.
     *
     * This used to draw a literal "M" in a rounded box, which is why the
     * dashboard did not look like the app it controls. Resolving
     * `applicationInfo.icon` means it follows the manifest — including a
     * themed/adaptive icon — instead of duplicating brand artwork here.
     *
     * Falls back to the previous glyph only if the icon cannot be loaded,
     * so a packaging problem degrades the look but never crashes the
     * overlay.
     */
    private fun buildAppIcon(context: Context): View {
        val holder = LinearLayout(context).apply {
            gravity = Gravity.CENTER
        }
        val icon = try {
            context.packageManager.getApplicationIcon(context.applicationInfo)
        } catch (_: Exception) {
            null
        }
        if (icon != null) {
            val size = metrics.iconPx
            val image = ImageView(context).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(size, size)
                contentDescription = "Mobile Gaming Streamer"
            }
            holder.addView(image)
            return holder
        }
        holder.background = rounded(metrics.iconPx / 2, metrics.iconBackground)
        val glyph = text(context, "M", (metrics.titleSp + 2), bold = true).apply {
            setTextColor(metrics.primaryTextColor)
        }
        holder.addView(glyph)
        return holder
    }

    /**
     * One statistic column. Its value is reserved at [sample], the widest
     * text the value can show, so the window width measured at build time
     * still holds when the numbers change (no reflow, no clipping).
     */
    private fun statColumn(context: Context, label: String, value: TextView, sample: String): View {
        val labelWidth = measureText(label, metrics.statLabelSp, bold = false, spacing = 0.06f)
        value.minWidth = maxOf(measureText(sample, metrics.statValueSp, bold = true), labelWidth)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(metrics.statPadHPx, 0, metrics.statPadHPx, 0)
            addView(value)
            addView(text(context, label, metrics.statLabelSp, bold = false).apply {
                setTextColor(metrics.secondaryTextColor)
                letterSpacing = 0.06f
            })
        }
    }

    /** Width in px of [value] at [sp] (scaled density), as the text will draw. */
    private fun measureText(value: String, sp: Int, bold: Boolean, spacing: Float = 0f): Int {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sp * context.resources.displayMetrics.scaledDensity
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            letterSpacing = spacing
        }
        return ceil(paint.measureText(value)).toInt()
    }

    private fun text(context: Context, value: String, sp: Int, bold: Boolean): TextView {
        val density = context.resources.displayMetrics.density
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

    private fun statValue(context: Context): TextView =
        text(context, LiveDashboardState.UNAVAILABLE, metrics.statValueSp, bold = true)
            .apply { setTextColor(metrics.primaryTextColor) }

    private fun controlButton(
        context: Context,
        label: String,
        color: Int,
        action: () -> Unit
    ): TextView = text(context, label, metrics.controlSp, bold = true).apply {
        setTextColor(color)
        gravity = Gravity.CENTER
        isClickable = true
        // A text-only control is hard to hit on a small overlay window, so
        // each one gets a real touch target and a little breathing room
        // instead of being as large as its glyphs.
        setPadding(metrics.controlPadHPx, metrics.controlPadVPx, metrics.controlPadHPx, metrics.controlPadVPx)
        minWidth = metrics.controlMinWidthPx
        minHeight = metrics.controlMinHeightPx
        setOnClickListener { action() }
    }

    private fun controlParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).also { it.gravity = Gravity.CENTER_VERTICAL }

    private fun applyAvailable(view: TextView, available: Boolean) {
        view.alpha = if (available) 1f else 0.45f
    }

    private fun separatorParams() = LinearLayout.LayoutParams(
        metrics.hairlinePx,
        metrics.separatorHeightPx
    ).also { it.gravity = Gravity.CENTER_VERTICAL }

    /** Fixed horizontal gap (a real child, so it occupies width). */
    private fun space(px: Int): View = View(context).also {
        it.layoutParams = LinearLayout.LayoutParams(px, 1)
    }

    private fun fixed(size: Int) = LinearLayout.LayoutParams(size, size)

    /**
     * Clay capsule: fully rounded ends (half the pill height), a translucent
     * fill and a light-to-shade rim. Half the pill height comes from the
     * metrics, not the view, which is still 0 at build time.
     */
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

}
