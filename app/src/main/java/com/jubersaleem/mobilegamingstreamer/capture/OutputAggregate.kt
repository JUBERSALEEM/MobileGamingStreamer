package com.jubersaleem.mobilegamingstreamer.capture

/**
 * N4 per-output state + aggregate session truth (pure).
 *
 * One session owns one capture, one encoder, and up to two RTMP
 * outputs. Each output moves through [OutputState] on its own
 * connection callbacks and its own retry budget; the aggregate
 * answers the two questions the UI, overlay, and notification ask:
 * is ANYTHING live, and what is each output doing.
 *
 * Failure isolation is explicit: a FAILED output never drags the
 * session down while the other output is CONNECTING, LIVE, or
 * RECONNECTING. The session ends only when the user stops it, when
 * the single output exhausts (single-output behavior, unchanged),
 * or when the LAST live-capable output exhausts in dual mode.
 *
 * Pure Kotlin with no Android dependencies.
 */
object OutputAggregate {
    /** One output's connection truth. */
    enum class OutputState {
        /** No URL configured (or never started). */
        IDLE,
        /** Socket handshake in flight. */
        CONNECTING,
        /** Frames flowing (first positive bitrate seen). */
        LIVE,
        /** Publishing accepted but video delivery is unhealthy; not disconnected. */
        DEGRADED,
        /** Inside a bounded retry episode. */
        RECONNECTING,
        /** Budget exhausted or auth refused; needs a fresh session. */
        FAILED,
        /** Cleanly stopped with the session. */
        STOPPED
    }

    data class OutputStatus(
        val label: String,
        val state: OutputState = OutputState.IDLE,
        /** Last smoothed outgoing bits/sec on this output (0 = none). */
        val bitrateBps: Long = 0L,
        val health: StreamHealth = StreamHealth.UNKNOWN,
        /** Retry attempts consumed by this output's driver. */
        val reconnects: Int = 0,
        /** Short honest tail ("auth refused", "retry 2/5", …). */
        val detail: String = ""
    )

    data class Aggregate(
        /** True when at least one output is LIVE. */
        val live: Boolean,
        /** True while at least one output can still go live. */
        val alive: Boolean,
        /** One dashboard line describing every configured output. */
        val outputsLine: String
    )

    /** Combine the primary with the optional secondary. */
    fun combine(primary: OutputStatus, secondary: OutputStatus?): Aggregate {
        val outputs = listOfNotNull(primary, secondary?.takeIf { it.state != OutputState.IDLE })
        val live = outputs.any { it.state == OutputState.LIVE }
        val alive = outputs.any {
            it.state == OutputState.CONNECTING ||
                it.state == OutputState.LIVE || it.state == OutputState.DEGRADED ||
                it.state == OutputState.RECONNECTING
        }
        return Aggregate(
            live = live,
            alive = alive,
            outputsLine = outputs.joinToString("  •  ") { describe(it) }
        )
    }

    /** True when the session must end: nothing live-capable remains. */
    fun sessionExhausted(primary: OutputStatus, secondary: OutputStatus?): Boolean {
        return !combine(primary, secondary).alive
    }

    /**
     * N-output combine: the primary plus any number of extra outputs
     * (the secondary is `extras[0]` when present). Same questions as
     * [combine]: is ANYTHING live, and can anything still go live.
     * IDLE extras (unconfigured slots) never join the line.
     */
    fun combineAll(primary: OutputStatus, extras: List<OutputStatus>): Aggregate {
        val outputs = listOf(primary) + extras.filter { it.state != OutputState.IDLE }
        val live = outputs.any { it.state == OutputState.LIVE }
        val alive = outputs.any {
            it.state == OutputState.CONNECTING ||
                it.state == OutputState.LIVE || it.state == OutputState.DEGRADED ||
                it.state == OutputState.RECONNECTING
        }
        return Aggregate(
            live = live,
            alive = alive,
            outputsLine = outputs.joinToString("  •  ") { describe(it) }
        )
    }

    /** N-output exhaustion: no live-capable output remains anywhere. */
    fun sessionExhaustedAll(primary: OutputStatus, extras: List<OutputStatus>): Boolean {
        return !combineAll(primary, extras).alive
    }

    internal fun describe(output: OutputStatus): String {
        val head = output.label + " " + when (output.state) {
            OutputState.IDLE -> "idle"
            OutputState.CONNECTING -> "connecting…"
            OutputState.LIVE -> "live" +
                (if (output.bitrateBps > 0L) " " + (output.bitrateBps / 1000) + " kbps" else "")
            OutputState.DEGRADED -> "degraded" + (if (output.detail.isNotBlank()) " (${output.detail})" else "")
            OutputState.RECONNECTING -> "retrying" +
                (if (output.detail.isNotBlank()) " (" + output.detail + ")" else "")
            OutputState.FAILED -> "failed" +
                (if (output.detail.isNotBlank()) " (" + output.detail + ")" else "")
            OutputState.STOPPED -> "stopped"
        }
        return head
    }
}
