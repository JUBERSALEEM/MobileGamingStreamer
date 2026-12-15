package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * Incremental message-row arithmetic for the floating chat panel.
 *
 * The rendered window is (most of the time) an interior slice of the
 * incoming window: the ring grows at the tail and drops at the head.
 * This object decides whether that interior match is safe — in which
 * case the overlay only removes a few head rows and appends a few
 * tail rows, instead of removeAllViews + re-measure per chat arrival.
 *
 * Contract: [shift] returns the number of rows dropped from the old
 * head such that the remaining old rows are identical to the first
 * that many rows of the new window. The caller then removes
 * [shift] rows from the box and mounts newIds.drop(remaining) rows
 * (an empty list when nothing new arrived). null means no such shift
 * exists — the caller must rebuild the window from scratch.
 *
 * Pure Kotlin, so it is unit-tested without Android.
 */
internal object OverlayChatRows {
    /**
     * @return the number of leading old rows to drop (0 when the old
     * window is a prefix of the new one), or null if no shift exists.
     */
    fun shift(renderedIds: List<String>, newIds: List<String>): Int? {
        if (renderedIds == newIds) return 0
        if (renderedIds.isEmpty()) return 0 // nothing to drop; mount everything
        // Skip at most the most-tail old row (k == rendered.size would mean
        // every old row is removed — that is not a shift, it is a rebuild).
        for (k in 0 until renderedIds.size) {
            val remaining = renderedIds.size - k
            if (remaining <= 0) continue
            if (renderedIds.drop(k) == newIds.take(remaining)) return k
        }
        return null
    }
}
