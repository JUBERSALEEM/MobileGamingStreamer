package com.jubersaleem.mobilegamingstreamer.capture

/** Safety policy, not a sustainable-device certification. OS status is not Celsius.
 * Only actual codec/render backpressure or fresh OS evidence can constrain work.
 * Audio, bitrate, resolution and destinations are never retuned here.
 */
internal class EncodedWorkloadGovernor {
    enum class Tier { NORMAL, WARNING, CONSTRAINED, CRITICAL, RECOVERING }
    data class Signal(val id: String, val requestedFps: Int, val backpressured: Boolean)
    data class Decision(val fps: Int, val tier: Tier, val message: String)
    private data class History(var fps: Int, var pressureAt: Long? = null,
        var coolAt: Long? = null, var thermal: Boolean = false)
    private val history = HashMap<String, History>()
    private var lastMs = 0L
    fun update(nowMs: Long, status: Int?, observedAtMs: Long?, signals: List<Signal>): Map<String, Decision> {
        require(nowMs >= 0 && signals.map { it.id }.distinct().size == signals.size)
        if (nowMs < lastMs) history.clear()
        lastMs = nowMs
        val os = status?.takeIf { it in 0..6 && observedAtMs != null && nowMs - observedAtMs in 0..15_000 }
        history.keys.retainAll(signals.map { it.id }.toSet())
        return signals.associate { signal ->
            val requested = signal.requestedFps.coerceIn(1, 120)
            val h = history.getOrPut(signal.id) { History(requested) }
            h.fps = minOf(h.fps, requested)
            val pressure = signal.backpressured || os != null && os >= 3
            if (pressure) { if (h.pressureAt == null) h.pressureAt = nowMs; h.coolAt = null }
            else h.pressureAt = null
            val critical = os != null && os >= 4
            val sustained = h.pressureAt?.let { nowMs - it >= 10_000 } == true
            var tier = if (pressure) Tier.WARNING else Tier.NORMAL
            if (critical || sustained) {
                h.thermal = h.thermal || (os != null && os >= 3)
                val cap = if (critical) 15 else 30
                h.fps = minOf(h.fps, requested, cap)
                tier = if (critical) Tier.CRITICAL else Tier.CONSTRAINED
            } else if (h.fps < requested) {
                tier = Tier.RECOVERING
                val cool = !pressure && (!h.thermal || os != null && os <= 1)
                if (cool) {
                    if (h.coolAt == null) h.coolAt = nowMs
                    if (nowMs - h.coolAt!! >= 120_000) {
                        // One gradual restoration step per stable two minutes.
                        h.fps = minOf(requested, h.fps + 15)
                        h.coolAt = nowMs
                        if (h.fps == requested) { tier = Tier.NORMAL; h.thermal = false }
                    }
                } else h.coolAt = null
            }
            signal.id to Decision(h.fps, tier,
                if (h.fps < requested) "Encoded workload safety: ${h.fps} FPS admission cap (requested $requested); $tier, " +
                    "OS=${os ?: "unavailable"}, consumerPressure=${signal.backpressured}. Resolution/bitrate/audio unchanged."
                else "Encoded admission target $requested FPS; $tier. Actual delivered FPS must be measured.")
        }
    }
}
