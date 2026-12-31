package com.jubersaleem.mobilegamingstreamer.capture

/** Monotonic, deterministic local-monitor budget. Never changes encoded output or audio.
 * OS thermal status/headroom are observations, not SoC temperature or an FPS promise.
 */
class ThermalWorkloadPolicy(
    /** Display-refresh ceiling for the local monitor; encoded output is never changed here. */
    private val maxPreviewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS
) {
    data class Budget(val previewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS,
        val constrained: Boolean = false,
        val message: String = "Thermal status unavailable. Preview policy only; encoded safety status is reported separately.")
    private var budget = Budget(maxPreviewFps)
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
                        "Encoded admission is governed separately; audio unchanged.")
            }
        } else {
            pressureSince = null
            if (cool && budget.constrained) {
                if (recoverySince == null) recoverySince = nowMs
                if (nowMs - recoverySince!! >= 120_000L) {
                    budget = Budget(maxPreviewFps, false, "Thermal pressure recovered for two minutes. Local monitor restored; encoded safety status is reported separately.")
                    recoverySince = null
                }
            } else recoverySince = null
        }
        if (budget.constrained) budget = budget.copy(message =
            "Local preview cap ${budget.previewFps} FPS (not stream FPS). See encoded workload safety status; audio unchanged. " +
                when {
                    pressure -> "Thermal pressure observed; OS status ${validStatus ?: "unavailable"}."
                    cool -> "Waiting for two minutes of stable cool evidence before restoring preview."
                    validStatus == null -> "Thermal status unavailable; cool recovery not confirmed."
                    else -> "OS status $validStatus; cool recovery not yet confirmed."
                })
        if (!budget.constrained) budget = budget.copy(message = when {
            pressure -> "Thermal pressure observed; monitoring persistence. Preview policy only; encoded safety status is reported separately."
            validStatus == null -> "Thermal status unavailable. Preview policy only; encoded safety status is reported separately."
            else -> "OS thermal status $validStatus. Sustainable 2K/60 is not yet device-verified. Preview policy only; encoded safety status is reported separately."
        })
        return budget
    }

    /** Copy preview safety history when the service replaces a session coordinator.
     * The old render owners retain no reference to the new policy instance. */
    internal fun copyHistory(): ThermalWorkloadPolicy = ThermalWorkloadPolicy(maxPreviewFps).also {
        it.budget = budget
        it.pressureSince = pressureSince
        it.recoverySince = recoverySince
        it.lastMs = lastMs
    }

    companion object {
        /** Critical OS or equivalent hot-battery/forecast evidence is not an appropriate
         * time to allocate a new GPU/codec session. Battery temperature is a proxy, not SoC. */
        internal fun startRefusal(status: Int?, evidence: SessionAdmission.ThermalEvidence? = null): String? {
            val critical = status in 4..6 || evidence != null && (
                evidence.thermalStatus in 4..6 ||
                    (evidence.batteryTempDeciC ?: 0) >= 480 ||
                    (evidence.thermalHeadroom?.takeIf { it.isFinite() } ?: 0f) >= 0.95f)
            return if (critical)
                "Device thermal status is critical. Let the device cool before starting; no output profile was lowered."
            else null
        }
    }
}

/** Owner-thread pacing for the optional local monitor only. No clock advances on a skipped draw. */
internal class PreviewFrameClock {
    private var lastNs: Long? = null
    private var nextDueNs = 0L
    private var previousFps = 0

    fun take(nowNs: Long, fps: Int): Boolean {
        val cap = fps.coerceIn(1, RefreshRatePolicy.MAX_DISPLAY_FPS)
        val period = 1_000_000_000L / cap
        val previous = lastNs
        // Rebase to the last actual draw on budget changes: reducing a cap
        // cannot admit an extra immediate frame; recovery does not replay debt.
        if (cap != previousFps) {
            nextDueNs = previous?.plus(period) ?: nowNs
            previousFps = cap
        }
        if (previous == null || nowNs < previous) nextDueNs = nowNs
        val slack = minOf(1_000_000L, period / 10)
        if (nowNs + slack < nextDueNs) return false
        // Advance the target phase, not lastDraw+period: that minimum-gap
        // scheme quantized a60fps preview to45fps on90Hz and48fps on144Hz.
        nextDueNs = if (nowNs - nextDueNs > period * 4) nowNs + period
            else nextDueNs + ((nowNs + slack - nextDueNs) / period + 1) * period
        lastNs = nowNs
        return true
    }
    fun reset() { lastNs = null; nextDueNs = 0; previousFps = 0 }
}
