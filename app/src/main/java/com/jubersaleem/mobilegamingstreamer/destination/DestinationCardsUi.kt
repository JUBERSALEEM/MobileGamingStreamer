package com.jubersaleem.mobilegamingstreamer.destination

/**
 * Presentation logic for the Live page's destination cards (pure).
 *
 * Phase 2 of the redesign (`docs/UI_REDESIGN_PLAN.md`): the Live page shows
 * ONE card per destination with an ON/OFF toggle, and the toggle count IS
 * the stream model — 1 ON = single, 2 ON = dual, all ON = multi. The
 * caption says it in plain words so nobody has to learn the terms.
 *
 * Per-card LIVE dots are parsed from the broadcast service's aggregate
 * outputs line ("YouTube live • YouTube vertical live") — matching a
 * segment's LABEL after stripping the state words, so "YouTube" never
 * lights up from a "YouTube vertical live" segment.
 *
 * Pure Kotlin with no Android or Compose dependencies.
 */
object DestinationCardsUi {

    /**
     * The plain-words caption under the cards for [enabledCount] toggled
     * ON. Never uses "dual"/"multi" without the plain explanation.
     */
    fun caption(enabledCount: Int): String = when {
        enabledCount <= 0 -> "Turn a destination ON, then GO LIVE."
        enabledCount == 1 -> "1 destination ON — single stream."
        enabledCount == 2 -> "2 destinations ON — both get the same stream (dual)."
        else -> "$enabledCount destinations ON — every one gets the stream (multi)."
    }

    /**
     * True when [outputsLine] (the service's per-output aggregate, segments
     * separated by "•") shows the destination named [label] LIVE.
     */
    fun isLive(outputsLine: String, label: String): Boolean {
        if (outputsLine.isBlank() || label.isBlank()) return false
        return outputsLine.split("•").any { segment ->
            segmentLabel(segment).equals(label.trim(), ignoreCase = true) &&
                segment.contains("live", ignoreCase = true)
        }
    }

    /**
     * One segment's destination label: the state words the service appends
     * ("live 4500 kbps", "connecting…", "retrying (2/5)", "failed (auth)",
     * "stopped", "idle") stripped off the head. The cut is case-insensitive
     * so "youtube LIVE" still resolves to "youtube".
     */
    fun segmentLabel(segment: String): String {
        val s = segment.trim()
        val lower = s.lowercase()
        var cut = s.length
        for (word in listOf("connecting", "live", "retrying", "failed", "stopped", "idle")) {
            val idx = lower.indexOf(" $word")
            if (idx in 0 until cut) cut = idx
        }
        return s.substring(0, cut).trim()
    }
}
