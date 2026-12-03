package com.jubersaleem.mobilegamingstreamer.capture

/** Monotonic, deterministic local-monitor budget. Never changes encoded output or audio.
 * OS thermal status/headroom are observations, not SoC temperature or an FPS promise.
 */
class ThermalWorkloadPolicy {
    data class Budget(val previewFps: Int = 60, val constrained: Boolean = false,
        val message: String = "Thermal status unavailable. Output quality unchanged.")
    private var budget = Budget()
    private var pressureSince: Long? = null
    private var recoverySince: Long? = null
    private var lastMs: Long? = null

    fun update(nowMs: Long, status: Int?, headroom: Float?): Budget {
        require(nowMs >= 0)
        if (lastMs?.let { nowMs < it } == true) { pressureSince = null; recoverySince = null }
        lastMs = nowMs
        val validStatus = status?.takeIf { it in 0..6 }
        val validHeadroom = headroom?.takeIf { it.isFinite() && it >= 0f }
        val critical = validStatus != null && validStatus >= 4
        val pressure = validStatus != null && validStatus >= 3 ||
            validHeadroom != null && validHeadroom >= 0.9f
        // Unknown does not mean cool and never triggers recovery.
        val cool = validStatus != null && validStatus <= 1 &&
            (validHeadroom == null || validHeadroom < 0.7f)
        if (critical || pressure) {
            recoverySince = null
            if (pressureSince == null) pressureSince = nowMs
            if (critical || nowMs - pressureSince!! >= 10_000L) {
                val cap = if (critical) 15 else 30
                budget = Budget(minOf(budget.previewFps, cap), true,
                    "Thermal pressure: local monitor limited to ${minOf(budget.previewFps, cap)} FPS. " +
                        "Encoded outputs and audio unchanged. Consider a lower output profile if pressure persists.")
            }
        } else {
            pressureSince = null
            if (cool && budget.constrained) {
                if (recoverySince == null) recoverySince = nowMs
                if (nowMs - recoverySince!! >= 120_000L) {
                    budget = Budget(60, false, "Thermal pressure recovered for two minutes. Local monitor restored; output quality unchanged.")
                    recoverySince = null
                }
            } else recoverySince = null
        }
        if (!budget.constrained) budget = budget.copy(message = when {
            pressure -> "Thermal pressure observed; monitoring persistence. Output quality unchanged."
            validStatus == null -> "Thermal status unavailable. Output quality unchanged."
            else -> "OS thermal status $validStatus. Sustainable 2K/60 is not yet device-verified. Output quality unchanged."
        })
        return budget
    }

    companion object {
        /** Critical OS pressure is not an appropriate time to allocate a new GPU/codec session. */
        fun startRefusal(status: Int?): String? = if (status != null && status in 4..6)
            "Device thermal status is critical. Let the device cool before starting; no output profile was lowered."
        else null
    }
}

/** Owner-thread pacing for the optional local monitor only. No clock advances on a skipped draw. */
internal class PreviewFrameClock {
    private var lastNs: Long? = null
    fun take(nowNs: Long, fps: Int): Boolean {
        val previous = lastNs
        if (previous != null && nowNs >= previous && nowNs - previous < 1_000_000_000L / fps.coerceIn(1, 60)) return false
        lastNs = nowNs
        return true
    }
    fun reset() { lastNs = null }
}
