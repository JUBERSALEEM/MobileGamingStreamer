package com.arcstream.studio.ui.model

import java.util.Locale

/** Shared, deterministic count-up timer text for preview and broadcast. */
internal fun timerDisplayText(startedAtEpochMs: Long, nowEpochMs: Long): String {
    val start = startedAtEpochMs.takeIf { it > 0L } ?: nowEpochMs
    val totalSeconds = ((nowEpochMs - start).coerceAtLeast(0L) / 1_000L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds / 60L) % 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
}
