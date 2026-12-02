package com.jubersaleem.mobilegamingstreamer.overlay

/** The normal floating pill's elements, in their required left-to-right order. */
enum class PillElement { APP_ICON, STATUS, WATCHING, LIKES, VIEWS, MSGS, TIME, EXPAND }

/**
 * One element of the normal pill. [caption] is the metric label, or null for an
 * element that has no label (icon, status chip, expand control). [value] is the
 * real value, or "—" when it is unavailable.
 */
data class PillItem(val element: PillElement, val caption: String?, val value: String)

/**
 * The normal pill's contract: exactly eight elements, always all present, in
 * one row. Nothing is hidden to make the row fit. The view renders this list
 * and decides nothing itself.
 *
 * LIKES sits with the live trio (WATCHING/LIKES/VIEWS): it is the video's
 * accumulated like count from the same stats poll, refreshed live like the
 * other two — never a button (the Data API has no free like action).
 *
 * Pure Kotlin, so the contract is unit-tested without Android.
 */
object FloatingPillLayout {

    /** The required order. The view must place the eight elements in this order. */
    val ORDER: List<PillElement> = listOf(
        PillElement.APP_ICON,
        PillElement.STATUS,
        PillElement.WATCHING,
        PillElement.LIKES,
        PillElement.VIEWS,
        PillElement.MSGS,
        PillElement.TIME,
        PillElement.EXPAND
    )

    /**
     * The eight items for one render. [nowMs] is the wall clock used only for
     * the TIME element. A value the state does not carry is "—", never a zero.
     */
    fun items(state: LiveDashboardState, nowMs: Long): List<PillItem> = listOf(
        PillItem(PillElement.APP_ICON, null, ""),
        PillItem(PillElement.STATUS, null, state.chipWord()),
        PillItem(PillElement.WATCHING, "WATCHING", FloatingMetrics.pillCount(state.watching)),
        PillItem(PillElement.LIKES, "LIKES", FloatingMetrics.pillCount(state.likes)),
        PillItem(PillElement.VIEWS, "VIEWS", FloatingMetrics.pillCount(state.views)),
        PillItem(PillElement.MSGS, "MSGS", FloatingMetrics.pillCount(state.messages)),
        PillItem(PillElement.TIME, "TIME", FloatingMetrics.duration(state.liveSinceMs, nowMs)),
        PillItem(PillElement.EXPAND, null, "")
    )
}
