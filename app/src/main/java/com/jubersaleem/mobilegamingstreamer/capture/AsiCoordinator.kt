package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session-scoped arbiter for existing workload policy recommendations.
 * It owns no codecs, threads, endpoints or Android resources. Callers collect
 * observations, submit recommendations under the monitor, then apply the returned
 * immutable plan on the resource's owner thread. Values are commands, NOT proof of
 * encoded or receiver output. A separate session gets a separate instance.
 */
internal class AsiCoordinator {
    enum class Risk { UNKNOWN, CLEAR, CAUTION, CRITICAL }
    enum class State { INITIALIZING, STABLE, CAUTION, ADAPTING, RECOVERING, CRITICAL }
    enum class BitrateAction { HOLD, DOWN, UP }
    data class ThermalInput(val status: Int?, val statusAtMs: Long?, val headroom: Float?,
        val headroomAtMs: Long?, val previewFps: Int)
    data class GroupInput(val id: String, val requestedFps: Int, val proposedFps: Int,
        val proposedSlots: Int, val backpressured: Boolean, val sharesNetworkEncoder: Boolean = false)
    data class GroupPlan(val requestedFps: Int, val recommendedFps: Int, val commandedFps: Int,
        val recommendedSlots: Int, val commandedSlots: Int, val reason: String)
    data class NetworkInput(val valid: Boolean, val action: BitrateAction,
        val requestedBps: Int, val appliedBps: Int, val proposedBps: Int?, val reason: String,
        val pressure: Boolean = false, val healthy: Boolean = false)
    data class BitratePlan(val requestedBps: Int, val recommendedBps: Int?, val commandedBps: Int?,
        val appliedBps: Int, val result: String, val reason: String)
    data class Plan(val sequence: Long = 0, val atMs: Long = 0, val state: State = State.INITIALIZING,
        val thermalRisk: Risk = Risk.UNKNOWN, val networkRisk: Risk = Risk.UNKNOWN,
        val thermalStatusAgeMs: Long? = null, val headroomAgeMs: Long? = null,
        val previewFps: Int = 60, val groups: Map<String, GroupPlan> = emptyMap(),
        val bitrate: BitratePlan? = null, val recoveryEligible: Boolean = false,
        val reason: String = "Waiting for observations", val rejected: List<String> = emptyList())

    private var thermal = ThermalInput(null, null, null, null, 60)
    private var sawHeadroom = false
    private var networkAtMs: Long? = null
    private var networkRisk = Risk.UNKNOWN
    // Unknown network is not evidence of recovery after observed congestion.
    // Before any observed pressure, however, ABR may be deliberately disabled.
    private var networkPressureLatched = false
    private var networkHealthySince: Long? = null
    private var captureHealthy: Boolean? = null
    private var groupsAtMs: Long? = null
    private var lastPreviewRecoveryMs: Long? = null
    private val groupRecoveryMs = mutableMapOf<String, Long>()
    private var prior = Plan()
    private var sequence = 0L

    private fun age(now: Long, at: Long?): Long? = at?.takeIf { it >= 0 && now >= it }?.let { now - it }
    private fun thermalRisk(now: Long): Risk {
        val status = thermal.status?.takeIf { it in 0..6 && age(now, thermal.statusAtMs)?.let { a -> a <= 15_000 } == true }
        val headroom = freshThermalHeadroom(now, thermal.headroom, thermal.headroomAtMs)
        if (status != null && status >= 4) return Risk.CRITICAL
        if (status != null && status >= 3 || headroom != null && headroom >= .9f) return Risk.CAUTION
        if (status == null || sawHeadroom && headroom == null) return Risk.UNKNOWN
        return if (status <= 1 && (headroom == null || headroom < .7f)) Risk.CLEAR else Risk.CAUTION
    }
    private fun effectiveNetwork(now: Long): Risk = if (age(now, networkAtMs)?.let { it <= 15_000 } == true) networkRisk else Risk.UNKNOWN
    private fun build(now: Long, groups: Map<String, GroupPlan> = prior.groups,
        preview: Int = prior.previewFps, bitrate: BitratePlan? = prior.bitrate,
        rejected: List<String> = emptyList(), reason: String): Plan {
        val t = thermalRisk(now)
        val n = effectiveNetwork(now)
        val state = when {
            t == Risk.CRITICAL -> State.CRITICAL
            t == Risk.CAUTION || n == Risk.CAUTION -> State.CAUTION
            groups.values.any { it.commandedFps < it.requestedFps || it.commandedSlots < 2 } -> State.ADAPTING
            t == Risk.UNKNOWN -> State.INITIALIZING
            rejected.isNotEmpty() -> State.RECOVERING
            else -> State.STABLE
        }
        return Plan(++sequence, now, state, t, n, age(now, thermal.statusAtMs), age(now, thermal.headroomAtMs),
            preview, groups, bitrate, t == Risk.CLEAR && n == Risk.CLEAR && captureHealthy == true,
            reason, rejected).also { prior = it }
    }

    /** Preview and group recovery cannot override present or unknown thermal risk. */
    @Synchronized fun updateThermal(now: Long, input: ThermalInput): Plan {
        require(now >= 0)
        thermal = input
        if (input.headroom?.let { it.isFinite() && it >= 0f } == true) sawHeadroom = true
        val target = input.previewFps.coerceIn(1, 60)
        val increasing = target > prior.previewFps
        val clear = thermalRisk(now) == Risk.CLEAR
        val cooldownReady = lastPreviewRecoveryMs?.let { age(now, it)?.let { a -> a >= 120_000 } == true } ?: true
        val blocked = increasing && (!clear || !cooldownReady)
        val preview = when {
            blocked -> prior.previewFps
            increasing -> minOf(target, prior.previewFps + 15).also { lastPreviewRecoveryMs = now }
            else -> target
        }
        return build(now, preview = preview,
            rejected = if (blocked) listOf("preview recovery: thermal evidence or cooldown not clear") else emptyList(),
            reason = "Thermal and preview policy arbitration")
    }

    /** Per-group pressure is local; a single slow destination does not cap siblings. */
    @Synchronized fun updateGroups(now: Long, inputs: List<GroupInput>, captureOk: Boolean?): Plan {
        require(now >= 0 && inputs.map { it.id }.distinct().size == inputs.size)
        captureHealthy = captureOk
        groupsAtMs = now
        val rejected = mutableListOf<String>()
        groupRecoveryMs.keys.retainAll(inputs.map { it.id }.toSet())
        val thermalClear = thermalRisk(now) == Risk.CLEAR
        val networkClear = !networkPressureLatched || effectiveNetwork(now) == Risk.CLEAR
        val groups = inputs.associate { input ->
            val old = prior.groups[input.id]
            val requested = input.requestedFps.coerceIn(1, 120)
            val recommended = input.proposedFps.coerceIn(1, requested)
            val slots = input.proposedSlots.coerceIn(1, 2)
            val blockRecovery = !thermalClear || input.backpressured || captureOk != true ||
                (input.sharesNetworkEncoder && !networkClear)
            val increasing = old != null && recommended > old.commandedFps
            val cooldownReady = groupRecoveryMs[input.id]?.let { age(now, it)?.let { a -> a >= 120_000 } == true } ?: true
            val fps = when {
                increasing && (blockRecovery || !cooldownReady) -> {
                    rejected += "${input.id}: FPS recovery held by pressure, unknown evidence or cooldown"
                    old!!.commandedFps.coerceAtMost(requested)
                }
                increasing -> minOf(recommended, old!!.commandedFps + 15).also { groupRecoveryMs[input.id] = now }
                else -> recommended
            }
            val limitedSlots = if (old != null && slots > old.commandedSlots && blockRecovery) {
                rejected += "${input.id}: render queue recovery held by pressure"
                old.commandedSlots
            } else slots
            input.id to GroupPlan(requested, recommended, fps, slots, limitedSlots,
                if (fps != recommended || limitedSlots != slots) "Recovery held by coordination" else "Existing safety policy recommendation accepted")
        }
        return build(now, groups = groups, rejected = rejected, reason = "Encoder and rendering workload arbitration")
    }

    /** Network proposals apply only to the shared encoder. Upward changes require
     * both the existing ABR hysteresis and clear thermal/capture/group conditions. */
    @Synchronized fun updateNetwork(now: Long, input: NetworkInput): Plan {
        require(now >= 0)
        val priorNetworkAt = networkAtMs
        networkAtMs = now
        val pressure = input.action == BitrateAction.DOWN || input.pressure
        if (!input.valid || !input.healthy || pressure || age(now, priorNetworkAt)?.let { it > 15_000 } == true)
            networkHealthySince = null
        if (input.valid && input.healthy && !pressure && networkHealthySince == null) networkHealthySince = now
        val stableHealthy = networkHealthySince?.let { now - it >= 90_000 } == true
        networkRisk = when {
            !input.valid -> Risk.UNKNOWN
            pressure -> Risk.CAUTION
            input.action == BitrateAction.UP || stableHealthy -> Risk.CLEAR
            networkPressureLatched -> Risk.CAUTION
            else -> Risk.CLEAR
        }
        if (networkRisk == Risk.CAUTION) networkPressureLatched = true
        if (networkRisk == Risk.CLEAR && (input.action == BitrateAction.UP || stableHealthy)) networkPressureLatched = false
        val target = input.proposedBps?.coerceAtMost(input.requestedBps)
        val allowUp = networkRisk == Risk.CLEAR && thermalRisk(now) == Risk.CLEAR && captureHealthy == true &&
            age(now, groupsAtMs)?.let { it <= 15_000 } == true && prior.groups.isNotEmpty() &&
            prior.groups.values.none { it.commandedFps < it.requestedFps || it.commandedSlots < 2 }
        val blocked = input.action == BitrateAction.UP && (!input.valid || !allowUp)
        val command = if (input.valid && !blocked && input.action != BitrateAction.HOLD) target else null
        val bp = BitratePlan(input.requestedBps, target, command, input.appliedBps,
            if (blocked) "REJECTED" else if (command == null) "HOLD" else "PENDING",
            if (blocked) "Bitrate recovery held by thermal, capture or encoder conditions" else input.reason)
        return build(now, bitrate = bp, rejected = if (blocked) listOf(bp.reason) else emptyList(),
            reason = "Network and device workload arbitration")
    }

    /** Called only after the actuator returns; a successful setter is not codec or receiver readback. */
    @Synchronized fun recordBitrateResult(now: Long, commanded: Int, succeeded: Boolean, applied: Int): Plan {
        val old = prior.bitrate ?: return prior
        if (old.commandedBps != commanded) return prior
        return build(now, bitrate = old.copy(appliedBps = applied,
            result = if (succeeded) "SETTER_RETURNED_UNVERIFIED" else "FAILED"),
            reason = if (succeeded) "Bitrate setter returned; output unverified" else "Bitrate setter failed")
    }
    /** Detach retired producer threads while preserving the preview safety history. */
    @Synchronized fun nextSession(): AsiCoordinator = AsiCoordinator().also { next ->
        next.thermal = thermal
        next.sawHeadroom = sawHeadroom
        next.lastPreviewRecoveryMs = lastPreviewRecoveryMs
        next.prior = Plan(previewFps = prior.previewFps)
    }
    @Synchronized fun snapshot(): Plan = prior
}
