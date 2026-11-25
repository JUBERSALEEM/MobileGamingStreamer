package com.jubersaleem.mobilegamingstreamer.overlay

/** Where the expanded card folds to when the user collapses it. */
enum class CollapseTarget { PILL, BUBBLE }

/**
 * Collapse rule for the expanded card. While a broadcast is live or starting,
 * the card folds back to the pill it came from. Otherwise it folds to the
 * bubble. The pill is used only when it exists, so a collapse never leaves the
 * user with nothing on screen.
 *
 * Pure Kotlin, so the rule is unit-tested without Android.
 */
fun collapseTarget(liveOrStarting: Boolean, pillAvailable: Boolean): CollapseTarget =
    if (liveOrStarting && pillAvailable) CollapseTarget.PILL else CollapseTarget.BUBBLE
