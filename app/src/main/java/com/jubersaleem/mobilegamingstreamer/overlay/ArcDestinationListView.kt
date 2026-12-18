package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.ProviderMarkAssets
import com.jubersaleem.mobilegamingstreamer.capture.OutputAggregate
import com.jubersaleem.mobilegamingstreamer.capture.OutputStatusCodec

/** Presentation of bounded output rows; no state is inferred and no actions are offered. */
internal class ArcDestinationListView(context: Context) : LinearLayout(context) {
    private var lastCodec: String? = null
    private var lastLine: String? = null

    init {
        orientation = VERTICAL
    }

    private var textColor = ArcOverlayStyle.TEXT
    private var accentColor = ArcOverlayStyle.BLUE

    fun applyTheme(palette: com.jubersaleem.mobilegamingstreamer.MgsPalette) {
        textColor = argbOf(palette.text)
        accentColor = argbOf(palette.primaryInk)
        val codec = lastCodec
        val line = lastLine.orEmpty()
        lastCodec = null
        lastLine = null
        render(codec, line)
    }

    fun render(codec: String?, outputsLine: String) {
        if (lastCodec == codec && lastLine == outputsLine) return
        lastCodec = codec
        lastLine = outputsLine
        removeAllViews()

        val decoded = codec?.let(OutputStatusCodec::decode)
        if (!decoded.isNullOrEmpty()) {
            decoded.forEach { status ->
                addRow(
                    record = OutputAggregate.describe(status),
                    markDrawable = ProviderMarkAssets.drawable(status.providerIdentity),
                    markBackground = ProviderMarkAssets.background(status.providerIdentity),
                    accessibleMark = "${ProviderMarkAssets.accessibleName(status.providerIdentity)} destination mark"
                )
            }
            return
        }

        val records = outputsLine.takeIf { it.isNotBlank() }?.split("  •  ")
            ?: listOf("— · No output telemetry")
        records.forEach { record ->
            addRow(record, null, null, "Stream destination")
        }
    }

    private fun addRow(
        record: String,
        markDrawable: Int?,
        markBackground: Int?,
        accessibleMark: String
    ) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
        }
        if (markDrawable != null && markBackground != null) {
            row.addView(
                ImageView(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(markBackground)
                    }
                    setImageResource(markDrawable)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(7), dp(7), dp(7), dp(7))
                    contentDescription = accessibleMark
                },
                LayoutParams(dp(36), dp(36)).apply { gravity = Gravity.CENTER_VERTICAL }
            )
        } else {
            row.addView(
                TextView(context).apply {
                    text = "↗"
                    textSize = 18f
                    gravity = Gravity.CENTER
                    setTextColor(accentColor)
                    contentDescription = accessibleMark
                },
                LayoutParams(dp(36), dp(48))
            )
        }
        row.addView(
            TextView(context).apply {
                text = record
                textSize = 12f
                setTextColor(textColor)
                typeface = Typeface.DEFAULT
                setPadding(dp(5), dp(5), dp(4), dp(5))
                // Keep long platform names and actual error details reachable; no state is inferred.
                maxLines = 6
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
