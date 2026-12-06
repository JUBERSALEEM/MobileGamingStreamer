package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * Part D: the single-row live dashboard's state and formatting rules.
 *
 * Kept pure (no Android, no Compose, no Service) so every honesty rule —
 * "never show a fabricated zero", "never claim live before confirmation",
 * "duration only from the confirmed start" — is unit-testable without a
 * device. The overlay view renders exactly this model and computes
 * nothing itself.
 *
 * The normal pill is ONE horizontal row of exactly eight elements (see
 * [FloatingPillLayout]):
 *
 * ```
 * [icon] [status] WATCHING VIEWS MSGS TIME [expand]
 * ```
 */
data class LiveDashboardState(
    /** Is at least one destination publishing right now? */
    val streaming: Boolean = false,
    /**
     * Authoritative LIVE claim. For YouTube Direct this is only true
     * after YouTube itself reports `lifeCycleStatus == "live"`; for a
     * custom RTMP destination it is the genuine socket state. Never set
     * merely because the foreground service exists.
     */
    val live: Boolean = false,
    /** Destination summary shown under the title ("YouTube · 1440p60"). */
    val destinations: String = "",
    /**
     * Transitional or failed states from the service (STOPPING, ERROR,
     * RECONNECTING). Null = use the streaming/live flags alone.
     */
    val floatingStatus: FloatingStatus? = null,
    /** Human stream title. */
    val title: String = "",
    /** Channel / account identity (or the destination name when absent). */
    val channel: String = "",
    /** Local wall ms when the session's dashboard opened (started line). */
    val startedAtMs: Long? = null,
    /** Messages genuinely received this session; null = chat not running. */
    val messages: Long? = null,
    /** Concurrent viewers; null = not published / unavailable. */
    val watching: Long? = null,
    /** Video's accumulated likes; null = not published / unavailable. */
    val likes: Long? = null,
    /** Total views; null = unavailable. */
    val views: Long? = null,
    /**
     * Authoritative live start (YouTube actualStartTime, or the custom
     * destination's confirmed connect time). Null = not live yet.
     */
    val liveSinceMs: Long? = null,
    /** Preview bitmap holder id (0 = show the honest placeholder). */
    val previewToken: Int = 0,
    /** Game identity (e.g. "BGMI"); blank = unknown, shown as "—". */
    val game: String = "",
    /** Output resolution label (e.g. "1440p"); blank = unknown. */
    val resolution: String = "",
    /** Output frame rate (e.g. 60); 0 = unknown, shown as "—". */
    val fps: Int = 0,
    /** Fresh session-owned ASI summary, or blank if unavailable. */
    val asiSummary: String = ""
) {
    /** Duration line: only ticks once LIVE has been confirmed. */
    fun durationText(nowMs: Long): String {
        val since = liveSinceMs ?: return NOT_LIVE
        return formatDuration(nowMs - since)
    }

    /**
     * The one-word status for the compact pill's chip. The six states come from
     * the service's floating status. LIVE appears only when the service reports
     * an active broadcast. Without a status, the flags decide: never LIVE unless live.
     */
    fun chipWord(): String = floatingStatus?.label() ?: when {
        live -> "LIVE"
        streaming -> "STARTING"
        else -> "IDLE"
    }

    /** Compact destination/status line for the info column. */
    fun statusLine(): String = when {
        floatingStatus == FloatingStatus.STOPPING -> "STOPPING"
        floatingStatus == FloatingStatus.DEGRADED -> "DEGRADED"
        floatingStatus == FloatingStatus.ERROR -> "ERROR"
        floatingStatus == FloatingStatus.RECONNECTING -> "RECONNECTING"
        floatingStatus == FloatingStatus.PARTIAL -> "PARTLY LIVE"
        !streaming -> "Stopped"
        live -> if (destinations.isBlank()) "LIVE" else "LIVE · $destinations"
        else -> if (destinations.isBlank()) "CONNECTING" else "CONNECTING · $destinations"
    }

    companion object {
        /**
         * The debug layout preview state. It is explicitly not broadcasting:
         * no LIVE, no counts, no FPS, no destination. Only the layout is real.
         */
        fun layoutPreview(): LiveDashboardState = LiveDashboardState(
            streaming = false,
            live = false,
            destinations = "",
            title = "Layout preview",
            channel = "Not broadcasting",
            startedAtMs = null,
            messages = null,
            watching = null,
            likes = null,
            views = null,
            liveSinceMs = null,
            game = "",
            resolution = "",
            fps = 0
        )

        /**
         * A labelled, worst-case sample for measuring the pill in the DEBUG
         * layout preview only. The real bar never uses it. Values are the
         * widest a live pill shows: 99.9K messages, 12.3K watching, 1:12:34.
         */
        fun measurementSample(status: FloatingStatus, nowMs: Long): LiveDashboardState {
            val active = status != FloatingStatus.IDLE
            val live = status == FloatingStatus.LIVE || status == FloatingStatus.STOPPING
            return LiveDashboardState(
                streaming = active,
                live = live,
                title = "Measurement sample",
                channel = "Debug only",
                messages = if (active) 99_900L else null,
                watching = if (active) 12_345L else null,
                likes = if (active) 4_321L else null,
                liveSinceMs = if (live) nowMs - 4_354_000L else null,
                floatingStatus = status,
                game = "",
                resolution = "",
                fps = 0
            )
        }

        /** Shown instead of a duration before LIVE is confirmed. */
        const val NOT_LIVE = "--:--"

        /** Shown when a number genuinely is not available. */
        const val UNAVAILABLE = "—"

        /**
         * Format a viewer/message/views count.
         *
         * Null is rendered as [UNAVAILABLE], NEVER as "0": a fabricated
         * zero reads as "nobody is watching" when the truth is "we do
         * not know yet".
         */
        fun formatCount(value: Long?): String = when {
            value == null -> UNAVAILABLE
            value < 1_000L -> value.toString()
            value < 1_000_000L -> trimZero((value / 100.0) / 10.0) + "K"
            else -> trimZero((value / 100_000.0) / 10.0) + "M"
        }

        /** `h:mm:ss` past an hour, `mm:ss` before it. */
        fun formatDuration(elapsedMs: Long): String {
            val total = (elapsedMs / 1000L).coerceAtLeast(0L)
            val hours = total / 3600L
            val minutes = (total % 3600L) / 60L
            val seconds = total % 60L
            return if (hours > 0) {
                hours.toString() + ":" + pad(minutes) + ":" + pad(seconds)
            } else {
                pad(minutes) + ":" + pad(seconds)
            }
        }

        /** Clock time for the "started" line ("13:42"). */
        fun formatClock(wallMs: Long?): String {
            if (wallMs == null || wallMs <= 0L) return UNAVAILABLE
            val calendar = java.util.Calendar.getInstance()
            calendar.timeInMillis = wallMs
            return pad(calendar.get(java.util.Calendar.HOUR_OF_DAY).toLong()) + ":" +
                pad(calendar.get(java.util.Calendar.MINUTE).toLong())
        }

        private fun trimZero(value: Double): String {
            val rounded = Math.round(value * 10.0) / 10.0
            return if (rounded == Math.floor(rounded) && !rounded.isInfinite()) {
                rounded.toLong().toString()
            } else {
                rounded.toString()
            }
        }

        private fun pad(value: Long): String = if (value < 10L) "0$value" else value.toString()
    }
}

/**
 * Which controls the single row exposes, and their enabled state.
 *
 * Kept separate from the view so "Stop is disabled when nothing is
 * streaming" is a testable rule rather than a Compose condition.
 */
data class LiveDashboardControls(
    val canStop: Boolean = false,
    val canPause: Boolean = false,
    val canOpenChat: Boolean = false,
    val canOpenSettings: Boolean = true,
    /** One-word state per enabled destination, for the status chip. */
    val destinationStates: List<String> = emptyList()
) {
    companion object {
        fun of(state: LiveDashboardState): LiveDashboardControls = LiveDashboardControls(
            canStop = state.streaming,
            // The engine has no pause/resume: never offer a control that
            // cannot do what it says.
            canPause = false,
            canOpenChat = state.streaming,
            canOpenSettings = true,
            destinationStates = if (state.destinations.isBlank()) {
                emptyList()
            } else {
                state.destinations.split(" + ").map { it.trim() }.filter { it.isNotEmpty() }
            }
        )
    }
}
