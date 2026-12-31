package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * Compact 3-tab command deck contract for the expanded floating card.
 *
 * Senior UX rationale: the previous five tabs STREAM / ASI / CHAT / AUDIO /
 * SETUP plus a "merged layout" toggle produced a horizontally scrolling tab
 * strip and a long vertically scrolling page where STOP and mute could scroll
 * out of thumb reach mid-game. The deck now has exactly three fixed-width tabs,
 * one scrollable body at a time, a pinned header and a pinned primary action.
 *
 * - CONTROL merges the live numbers, destinations, bitrate presets and ASI
 *   essentials (the old STREAM + SETUP + ASI).
 * - AUDIO owns only routing/mute controls (the old AUDIO).
 * - CHAT owns the live chat surface (no second CHAT button elsewhere).
 *
 * Pure Kotlin so the tab contract is unit-tested without Android.
 */
internal object FloatingDeckTabs {
    enum class Tab(val title: String, val contentDescription: String) {
        CONTROL("CONTROL", "Stream control, stats, bitrate and adaptive streaming"),
        AUDIO("AUDIO", "Speaker, stream audio and microphone controls"),
        CHAT("CHAT", "Live chat")
    }

    val ORDER: List<Tab> = listOf(Tab.CONTROL, Tab.AUDIO, Tab.CHAT)

    /** Exactly three fixed tabs; no horizontal scrolling and no merged long page. */
    const val TAB_COUNT = 3
    const val TAB_HEIGHT_DP = 46
    const val HEADER_HEIGHT_DP = 46
    const val ACTION_BAR_HEIGHT_DP = 56
    const val MAX_WIDTH_DP = 420
    const val MAX_HEIGHT_DP = 496

    fun defaultTab(): Tab = Tab.CONTROL

    fun fromTitle(value: String?): Tab = ORDER.firstOrNull { it.title == value } ?: defaultTab()
}
