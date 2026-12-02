package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Presentation of OutputAggregate's existing delimited diagnostic records; never invents states/actions. */
internal class ArcDestinationListView(context:Context):LinearLayout(context) {
    private var lastLine:String?=null
    init { orientation=VERTICAL }
    private var textColor = ArcOverlayStyle.TEXT
    private var accentColor = ArcOverlayStyle.BLUE
    fun applyTheme(palette: com.jubersaleem.mobilegamingstreamer.MgsPalette) {
        textColor = argbOf(palette.text)
        accentColor = argbOf(palette.primaryInk)
        val line = lastLine ?: ""
        lastLine = null
        render(line)
    }
    fun render(outputsLine:String) {
        if(lastLine==outputsLine)return
        lastLine=outputsLine
        removeAllViews()
        val records=outputsLine.takeIf{it.isNotBlank()}?.split("  •  ") ?: listOf("— · No output telemetry")
        for(record in records) {
            val row=LinearLayout(context).apply{orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(48)}
            row.addView(TextView(context).apply {
                text="↗";textSize=18f;gravity=Gravity.CENTER;setTextColor(accentColor)
                contentDescription="Stream destination"
            },LayoutParams(dp(36),dp(48)))
            row.addView(TextView(context).apply {
                text=record;textSize=12f;setTextColor(textColor);typeface=Typeface.DEFAULT
                setPadding(dp(5),dp(5),dp(4),dp(5))
                // Keep long platform names and actual error details reachable; no state is inferred.
                maxLines=6
            },LayoutParams(0,LayoutParams.WRAP_CONTENT,1f))
            addView(row,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT))
        }
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
}
