package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * The values shown on the expanded card. Every function takes the real source
 * value and returns [UNAVAILABLE] when that value is not known right now.
 * Nothing is estimated or defaulted to zero.
 *
 * Sources (all from the broadcast service's status broadcast or its prefs):
 * - viewers: YouTube concurrent viewer count (stats poll). Only while active.
 * - chat: messages received by ChatBus this session. Null until the first one.
 * - duration: YouTube-confirmed live start. Only once live is confirmed.
 * - resolution: the encoder output rung. Only while the broadcast is active.
 * - fps: measured encoder output frame rate. Only while active.
 * - bitrate: measured transport bitrate, in bits per second. Only while active.
 * - connection: the output list plus primary/secondary reconnect counts.
 *
 * Pure Kotlin, so it is unit-tested without Android.
 */
object FloatingMetrics {
    const val UNAVAILABLE = LiveDashboardState.UNAVAILABLE

    fun viewers(active: Boolean, concurrent: Long): String =
        LiveDashboardState.formatCount(if (active && concurrent >= 0L) concurrent else null)

    fun chatMessages(count: Long?): String = LiveDashboardState.formatCount(count)

    /**
     * One labelled pill statistic, such as "WATCHING 1.2K", or null when the
     * value is not real. The pill omits an unavailable statistic rather than
     * reserving room for it or showing a placeholder.
     */
    fun pillStat(label: String, value: Long?): String? =
        if (value == null || value < 0L) null
        else label + " " + LiveDashboardState.formatCount(value)

    /** The pill's elapsed time since the YouTube-confirmed live start, or null before then. */
    fun pillDuration(liveStartMs: Long?, nowMs: Long): String? =
        if (liveStartMs == null || liveStartMs <= 0L) null
        else LiveDashboardState.formatDuration(nowMs - liveStartMs)

    fun duration(liveStartMs: Long?, nowMs: Long): String =
        if (liveStartMs == null || liveStartMs <= 0L) UNAVAILABLE
        else LiveDashboardState.formatDuration(nowMs - liveStartMs)

    fun resolution(active: Boolean, label: String): String =
        if (active && label.isNotBlank()) label.trim() else UNAVAILABLE

    fun fps(active: Boolean, fps: Int): String =
        if (active && fps > 0) fps.toString() else UNAVAILABLE

    fun bitrate(active: Boolean, measuredBitsPerSecond: Long): String =
        if (active && measuredBitsPerSecond > 0L) "${measuredBitsPerSecond / 1000L} kbps" else UNAVAILABLE

    fun connection(outputs: String, retriesPrimary: Int, retriesSecondary: Int): String {
        if (outputs.isBlank()) return UNAVAILABLE
        return "$outputs • retries $retriesPrimary/$retriesSecondary"
    }
}
