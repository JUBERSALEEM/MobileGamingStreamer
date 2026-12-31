package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity

/** Per-output connection truth plus aggregate session truth (pure Kotlin). */
object OutputAggregate {
    private const val MAX_DESCRIPTION_DETAIL_CHARS = 240

    enum class OutputState { IDLE, CONNECTING, LIVE, DEGRADED, RECONNECTING, FAILED, STOPPED }

    data class OutputStatus(
        val label: String,
        val state: OutputState = OutputState.IDLE,
        /** Last smoothed outgoing bits/sec on this output (0 = none). */
        val bitrateBps: Long = 0L,
        val health: StreamHealth = StreamHealth.UNKNOWN,
        /** Retry attempts consumed by this output's driver. */
        val reconnects: Int = 0,
        /** Short honest tail, sanitized before display or transport. */
        val detail: String = "",
        /** Derived from the owning endpoint host; unknown destinations stay generic RTMP. */
        val providerIdentity: RtmpProviderIdentity = RtmpProviderIdentity.GENERIC_RTMP
    ) {
        override fun toString(): String = OutputStatusCodec.safeSummary(this)
    }

    data class Aggregate(
        val live: Boolean,
        val alive: Boolean,
        val outputsLine: String,
        /** Bounded status transport for Activity and overlay consumers. */
        val outputsCodec: String = ""
    )

    fun combine(primary: OutputStatus, secondary: OutputStatus?): Aggregate =
        combineAll(primary, listOfNotNull(secondary?.takeIf { it.state != OutputState.IDLE }))

    fun sessionExhausted(primary: OutputStatus, secondary: OutputStatus?): Boolean =
        !combine(primary, secondary).alive

    /** Bound output count and row fields before constructing any status transport. */
    fun combineAll(primary: OutputStatus, extras: List<OutputStatus>): Aggregate {
        val rows = ArrayList<OutputStatus>(OutputStatusCodec.MAX_ROWS)
        rows += OutputStatusCodec.bounded(primary)
        var live = primary.state == OutputState.LIVE
        var alive = isAlive(primary.state)
        var omitted = 0
        for (extra in extras) {
            if (extra.state == OutputState.IDLE) continue
            live = live || extra.state == OutputState.LIVE
            alive = alive || isAlive(extra.state)
            if (rows.size < OutputStatusCodec.MAX_ROWS) rows += OutputStatusCodec.bounded(extra)
            else omitted++
        }
        if (omitted > 0) {
            val omittedRows = omitted + if (rows.size == OutputStatusCodec.MAX_ROWS) 1 else 0
            if (rows.size == OutputStatusCodec.MAX_ROWS) rows.removeAt(rows.lastIndex)
            rows += OutputStatusCodec.bounded(OutputStatus(
                label = "Additional outputs",
                state = OutputState.FAILED,
                detail = "$omittedRows output status row(s) omitted by the ${OutputStatusCodec.MAX_ROWS}-row safety limit"
            ))
        }
        val line = rows.joinToString("  •  ") { describe(it) }
        val wire = OutputStatusCodec.encode(rows) ?: ""
        return Aggregate(live, alive, line, wire)
    }

    fun sessionExhaustedAll(primary: OutputStatus, extras: List<OutputStatus>): Boolean =
        !combineAll(primary, extras).alive

    private fun isAlive(state: OutputState): Boolean = when (state) {
        OutputState.CONNECTING, OutputState.LIVE, OutputState.DEGRADED, OutputState.RECONNECTING -> true
        OutputState.IDLE, OutputState.FAILED, OutputState.STOPPED -> false
    }

    internal fun describe(output: OutputStatus): String {
        val safe = OutputStatusCodec.bounded(output)
        val detail = safe.detail.let { raw ->
            if (raw.length <= MAX_DESCRIPTION_DETAIL_CHARS) raw
            else raw.take(MAX_DESCRIPTION_DETAIL_CHARS - 1) + "…"
        }
        return safe.label + " " + when (safe.state) {
            OutputState.IDLE -> "idle"
            OutputState.CONNECTING -> "connecting…"
            OutputState.LIVE -> "live" +
                (if (safe.bitrateBps > 0L) " " + (safe.bitrateBps / 1000) + " kbps" else "")
            OutputState.DEGRADED -> "degraded" + (if (detail.isNotBlank()) " ($detail)" else "")
            OutputState.RECONNECTING -> "retrying" +
                (if (detail.isNotBlank()) " ($detail)" else "")
            OutputState.FAILED -> "failed" +
                (if (detail.isNotBlank()) " ($detail)" else "")
            OutputState.STOPPED -> "stopped"
        }
    }
}
