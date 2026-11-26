package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * The values shown on the floating pill and the expanded card. Every function
 * takes the real source value and returns [UNAVAILABLE] when that value is not
 * known right now. Nothing is estimated, defaulted to zero, or reused stale.
 *
 * Sources (all from the broadcast service's status broadcast or its prefs):
 * - watching: YouTube concurrent viewer count (stats poll). Only while active.
 * - views: YouTube total view count (stats poll). Only while active. Never the
 *   same field as watching.
 * - messages: chat messages received by ChatBus this session. Null until the
 *   first one. The service resets the counter when a new session starts.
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

    /** Concurrent viewers. Real only while the broadcast is active and the destination supplied a count. */
    fun viewers(active: Boolean, concurrent: Long): String =
        LiveDashboardState.formatCount(if (active && concurrent >= 0L) concurrent else null)

    /** Total views. Real only while active and supplied. Distinct from concurrent viewers. */
    fun views(active: Boolean, total: Long): String =
        LiveDashboardState.formatCount(if (active && total >= 0L) total else null)

    fun chatMessages(count: Long?): String = LiveDashboardState.formatCount(count)

    /**
     * This session's message count for MESSAGES. [received] is null until chat
     * has delivered at least one message. A connected chat with none yet is a
     * real zero. A disconnected chat stays unknown, so the figure reads "—".
     */
    fun sessionMessages(chatConnected: Boolean, received: Long?): Long? =
        received ?: if (chatConnected) 0L else null

    /** A pill count: the real value, or [UNAVAILABLE] when it is null or negative. Never zero by default. */
    fun pillCount(value: Long?): String = LiveDashboardState.formatCount(value?.takeIf { it >= 0L })

    /** The stream title, or [UNAVAILABLE] when none is set. Never the app name as a substitute. */
    fun title(title: String): String = title.trim().ifBlank { UNAVAILABLE }

    /** Elapsed time since the YouTube-confirmed live start, or [UNAVAILABLE] before then. */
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
