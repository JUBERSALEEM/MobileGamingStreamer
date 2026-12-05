package com.jubersaleem.mobilegamingstreamer.capture

/** Common-encoder recovery gate. Socket health is not measured uplink capacity or receiver playback.
 * Failed/removed destinations are omitted by the caller; connecting or reconnecting ones stay
 * eligible but cannot provide positive recovery evidence. This object makes no bitrate changes. */
internal object SharedNetworkHealth {
    private const val MAX_AGE_MS = 15_000L
    data class Destination(val slot: Int, val ready: Boolean, val health: StreamHealth, val sampledAtMs: Long?,
        val queuePressure: Boolean = false)
    data class Assessment(val healthy: Boolean, val pressured: Boolean,
        val limitingSlots: List<Int>, val unknownSlots: List<Int>, val freshQueuePressure: Boolean = false)

    fun assess(nowMs: Long, destinations: List<Destination>): Assessment {
        require(nowMs >= 0 && destinations.map { it.slot }.distinct().size == destinations.size)
        val limiting = mutableListOf<Int>()
        val unknown = mutableListOf<Int>()
        var queuePressure = false
        for (destination in destinations) {
            val at = destination.sampledAtMs
            val fresh = at != null && at >= 0 && nowMs >= at && nowMs - at <= MAX_AGE_MS
            if (fresh && destination.ready && destination.queuePressure) queuePressure = true
            when {
                !fresh -> unknown += destination.slot
                destination.health == StreamHealth.DEGRADED || destination.health == StreamHealth.STALLED ->
                    limiting += destination.slot
                !destination.ready || destination.health != StreamHealth.HEALTHY -> unknown += destination.slot
            }
        }
        return Assessment(destinations.isNotEmpty() && limiting.isEmpty() && unknown.isEmpty(),
            limiting.isNotEmpty(), limiting, unknown, queuePressure)
    }
}
