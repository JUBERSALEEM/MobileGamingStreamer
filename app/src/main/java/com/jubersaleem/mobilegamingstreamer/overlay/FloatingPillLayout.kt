package com.jubersaleem.mobilegamingstreamer.overlay

/** The transparent glass HUD pill's elements, left to right. */
enum class PillElement { STATUS, WATCHING, VIEWS, MSGS, TIME, EXPAND }

/**
 * One element of the normal pill. [caption] is the metric label, or null for an
 * element that has no label (status chip, expand control). [value] is the real
 * value, or "—" when it is unavailable.
 */
data class PillItem(val element: PillElement, val caption: String?, val value: String)

/**
 * The normal pill's contract: six elements, always all present in one row.
 *
 * Redesigned from the old eight-element dense strip: the redundant app icon
 * and the low-value LIKES count were removed from the HUD so the game stays
 * visible through a genuinely translucent capsule and every remaining metric
 * has breathing room and a consistent vector icon. Status is a single line
 * (ASI detail lives in the card's CONTROL tab); the expand chevron is the only
 * affordance on the right.
 *
 * Pure Kotlin, so the contract is unit-tested without Android.
 */
object FloatingPillLayout {
    val ORDER: List<PillElement> = listOf(
        PillElement.STATUS,
        PillElement.WATCHING,
        PillElement.VIEWS,
        PillElement.MSGS,
        PillElement.TIME,
        PillElement.EXPAND
    )

    fun items(state: LiveDashboardState, nowMs: Long): List<PillItem> = listOf(
        PillItem(PillElement.STATUS, null, state.chipWord()),
        PillItem(PillElement.WATCHING, "WATCHING", FloatingMetrics.pillCount(state.watching)),
        PillItem(PillElement.VIEWS, "VIEWS", FloatingMetrics.pillCount(state.views)),
        PillItem(PillElement.MSGS, "MSGS", FloatingMetrics.pillCount(state.messages)),
        PillItem(PillElement.TIME, "TIME", FloatingMetrics.duration(state.liveSinceMs, nowMs)),
        PillItem(PillElement.EXPAND, null, "")
    )
}
