package com.jubersaleem.mobilegamingstreamer.capture

/** Common-encoder recovery gate. Socket health is not measured uplink capacity or receiver playback.
 * Failed/removed destinations are omitted by the caller; connecting or reconnecting ones stay
 * eligible but cannot provide positive recovery evidence. This object makes no bitrate changes. */
internal object SharedNetworkHealth {
    private const val MAX_AGE_MS = 15_000L
    data class Destination(val slot: Int, val ready: Boolean, val health: StreamHealth, val sampledAtMs: Long?,
        val queuePressure: Boolean = false, val socketWriteBps: Double? = null,
        val sampledGeneration: Long? = null, val currentGeneration: Long? = null)
    data class Assessment(val healthy: Boolean, val pressured: Boolean,
        val limitingSlots: List<Int>, val unknownSlots: List<Int>, val freshQueuePressure: Boolean = false,
        val pressuredWriteBps: Double? = null, val slowestWriteBps: Double? = null,
        val pressuredSlot: Int? = null, val slowestSlot: Int? = null,
        val allFreshQueuePressure: Boolean = false, val memberSlots: Set<Int> = emptySet(),
        val memberGenerations: Map<Int, Long?> = emptyMap())

    /** Shared codec output is independent of which destination is primary.
     * A recent non-empty counter window means local progress, not playback. */
    fun codecProgress(nowMs: Long, window: EncoderOutputEvidence.Window?): Boolean =
        window != null && window.startMs >= 0 && window.endMs > window.startMs &&
            nowMs >= window.endMs && nowMs - window.endMs <= MAX_AGE_MS &&
            window.frames > 0 && window.bytes > 0

    fun assess(nowMs: Long, destinations: List<Destination>): Assessment {
        require(nowMs >= 0 && destinations.map { it.slot }.distinct().size == destinations.size)
        val limiting = mutableListOf<Int>()
        val unknown = mutableListOf<Int>()
        var queuePressure = false
        val allRates = mutableListOf<Pair<Int, Double>>()
        val pressureRates = mutableListOf<Pair<Int, Double>>()
        for (destination in destinations) {
            val at = destination.sampledAtMs
            val fresh = at != null && at >= 0 && nowMs >= at && nowMs - at <= MAX_AGE_MS &&
                destination.sampledGeneration == destination.currentGeneration
            val rate = destination.socketWriteBps?.takeIf { it.isFinite() && it >= 0.0 }
            if (fresh && destination.ready && rate != null) allRates += destination.slot to rate
            if (fresh && destination.ready && destination.queuePressure) {
                queuePressure = true
                if (rate != null) pressureRates += destination.slot to rate
            }
            when {
                !fresh -> unknown += destination.slot
                destination.health == StreamHealth.DEGRADED || destination.health == StreamHealth.STALLED ->
                    limiting += destination.slot
                !destination.ready || destination.health != StreamHealth.HEALTHY -> unknown += destination.slot
            }
        }
        val pressured = pressureRates.minByOrNull { it.second }
        val slowest = allRates.minByOrNull { it.second }.takeIf { allRates.size == destinations.size }
        return Assessment(destinations.isNotEmpty() && limiting.isEmpty() && unknown.isEmpty(),
            limiting.isNotEmpty(), limiting, unknown, queuePressure, pressured?.second,
            slowest?.second, pressured?.first, slowest?.first,
            destinations.isNotEmpty() && pressureRates.size == destinations.size,
            destinations.map { it.slot }.toSet(), destinations.associate { it.slot to it.currentGeneration })
    }
}
