package com.jubersaleem.mobilegamingstreamer

/** UI-only timings and direction. Never changes capture clocks or background work. */
internal object StudioMotionPolicy {
    const val PAGE_MS = 200
    const val POPUP_MS = 220
    private val tabs = listOf("STREAM", "SCENES", "ACCOUNTS", "OUTPUT_ENGINEERING", "DIAGNOSTICS")
    fun direction(from: String, to: String): Int {
        val a = tabs.indexOf(from)
        val b = tabs.indexOf(to)
        return if (a < 0 || b < 0 || a == b) 0 else if (b > a) 1 else -1
    }
    fun duration(enabled: Boolean, popup: Boolean = false): Int =
        if (!enabled) 0 else if (popup) POPUP_MS else PAGE_MS
    fun selectionFeedback(enabled: Boolean, selected: Boolean): Boolean = enabled && !selected
}
