package com.jubersaleem.mobilegamingstreamer.capture

/** Coordinated speculative-work budget. Never retunes encoded quality, resolution, FPS,
 * audio or network policy. A one-slot budget prevents rendering ahead of a slow encoder;
 * healthy groups retain pipelining. Encoded quality changes are advisory only.
 */
internal class PerOutputThermalPolicy {
    /** [aggregatePixelsPerSecond] and [multiStreamSustainedExcess] carry session-wide
     * multi-stream pressure; speculative work is bounded once, not per healthy sibling. */
    data class Signal(val id: String, val pixelsPerSecond: Long, val backpressured: Boolean,
        val aggregatePixelsPerSecond: Long = 0L, val multiStreamSustainedExcess: Boolean = false)
    data class Decision(val slots: Int, val reason: String, val qualityChangeAdvisory: Boolean)
    private data class History(var slots: Int = 2, var pressureAt: Long? = null,
        var coolAt: Long? = null, var changedAt: Long = Long.MIN_VALUE / 2, var global: Boolean = false)
    private val history = linkedMapOf<String, History>()
    private var severeAt: Long? = null
    private var previousMs = 0L
    fun update(nowMs: Long, status: Int?, observationMs: Long?, signals: List<Signal>,
        deviceHeat: Boolean = false): Map<String, Decision> {
        require(nowMs >= 0 && signals.map { it.id }.distinct().size == signals.size)
        if (nowMs < previousMs) { history.clear(); severeAt = null }
        previousMs = nowMs
        val known = status?.takeIf { it in 0..6 && observationMs != null && nowMs - observationMs in 0..15_000L }
        val severe = known != null && known >= 3 || deviceHeat
        if (severe && severeAt == null) severeAt = nowMs
        if (!severe) severeAt = null
        val sustained = severeAt?.let { nowMs - it >= 10_000 } == true
        val critical = known != null && known >= 4
        history.keys.retainAll(signals.map { it.id }.toSet())
        // One device-wide budget: in severe or sustained aggregate multi-stream pressure
        // target the most expensive group first, not every healthy destination because a
        // single consumer is slow.
        val aggregateExcess = signals.any { it.multiStreamSustainedExcess }
        val deviceWideActive = severe || aggregateExcess
        val heaviest = signals.maxWithOrNull(compareBy<Signal> { it.pixelsPerSecond }.thenBy { it.id })?.id
        return signals.associate { signal ->
            val h = history.getOrPut(signal.id) { History() }
            if (signal.backpressured) { if (h.pressureAt == null) h.pressureAt = nowMs } else h.pressureAt = null
            val local = h.pressureAt?.let { nowMs - it >= 2_000 } == true
            val device = critical || sustained && (signal.backpressured || signal.id == heaviest) ||
                signal.multiStreamSustainedExcess
            if (local || device) {
                h.coolAt = null
                if (h.slots == 2 && nowMs - h.changedAt >= 30_000) { h.slots = 1; h.changedAt = nowMs }
                h.global = h.global || device
            } else {
                val cool = !signal.backpressured && (!h.global || !deviceWideActive && known != null && known <= 1)
                if (cool) {
                    if (h.coolAt == null) h.coolAt = nowMs
                    if (h.slots == 1 && nowMs - h.coolAt!! >= 60_000 && nowMs - h.changedAt >= 30_000) {
                        h.slots = 2; h.changedAt = nowMs; h.global = false
                    }
                } else h.coolAt = null
            }
            signal.id to Decision(h.slots, when {
                h.slots == 1 && h.global -> "OS/device thermal pressure: speculative composition bounded to one frame; encoded profile unchanged"
                h.slots == 1 -> "Local consumer backpressure: one frame in flight; siblings unchanged"
                known == null -> "Thermal observation unavailable/stale; no encoded quality change"
                else -> "Two-frame pipeline; encoded profile unchanged"
            }, sustained || critical || signal.multiStreamSustainedExcess)
        }
    }
}
