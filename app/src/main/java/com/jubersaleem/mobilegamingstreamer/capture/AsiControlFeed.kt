package com.jubersaleem.mobilegamingstreamer.capture

/** A session-scoped, bounded projection of the coordinator. It does not decide,
 * control or own streaming resources. The sink is called under this small lock and
 * must not call the coordinator. Tokens reject late callbacks from retired owners. */
internal class AsiControlFeed(private val sink: (Snapshot) -> Unit) {
    data class Event(val atMs: Long, val title: String, val detail: String)
    data class Snapshot(val plan: AsiCoordinator.Plan? = null, val history: List<Event> = emptyList())
    private var generation = 0L
    private var active = false
    private var snapshot = Snapshot()
    private val history = java.util.ArrayDeque<Event>()

    @Synchronized fun begin(allowEvents: Boolean): Long {
        generation++
        active = allowEvents
        history.clear()
        snapshot = Snapshot()
        sink(snapshot)
        return generation
    }

    @Synchronized fun publish(ticket: Long, plan: AsiCoordinator.Plan, onAccepted: () -> Unit = {}) {
        if (!active || ticket != generation) return
        val previous = snapshot.plan
        if (previous != null && (previous.sessionId != plan.sessionId || plan.sequence <= previous.sequence)) return
        fun event(title: String, detail: String) {
            if (history.size == 32) history.removeFirst()
            history.addLast(Event(plan.atMs, title, detail))
        }
        if (previous == null || previous.state != plan.state || previous.thermalRisk != plan.thermalRisk || previous.networkRisk != plan.networkRisk) {
            event("ASI state", "${plan.state.name.lowercase().replace('_', ' ')} · thermal ${plan.thermalRisk.name.lowercase()} · local network ${plan.networkRisk.name.lowercase()}")
        }
        if (previous != null && previous.previewFps != plan.previewFps)
            event("Preview policy", "Planned local preview cap ${plan.previewFps} fps; visual pacing is not independently verified")
        if (previous != null && previous.groups != plan.groups) {
            val changed = plan.groups.values.count { it.commandedFps < it.requestedFps || it.commandedSlots < 2 }
            event("Encoder workload plan", "$changed of ${plan.groups.size} groups have a reduced pacing or queue plan; application is not verified here")
        }
        for ((group, evidence) in plan.fpsOutputEffects) {
            val old = previous?.fpsOutputEffects?.get(group)
            if (old?.commandId != evidence.commandId || old.state != evidence.state) {
                val detail = when (evidence.state) {
                    FpsOutputEffect.State.AWAITING_OUTPUT -> "Pacing callback returned for ${evidence.targetFps} fps; awaiting codec output."
                    FpsOutputEffect.State.INCONCLUSIVE -> "Post-command codec output is insufficient or quiet; recovery held."
                    FpsOutputEffect.State.OUTPUT_WITHIN_BAND -> "Local codec cadence observed within target band; causality and receiver remain unverified."
                    FpsOutputEffect.State.OUTPUT_ABOVE_BAND -> "Local codec cadence above target band; recovery held."
                    FpsOutputEffect.State.APPLICATION_FAILED -> "Pacing callback failed; actual effect is unknown."
                }
                event("Pacing output", detail)
            }
        }
        for (group in plan.uncertainBitrateGroups - previous?.uncertainBitrateGroups.orEmpty()) {
            event("Bitrate target uncertain", "A command for $group failed or could not be confirmed; automatic changes are held. The codec may have changed before failure.")
        }
        for (group in previous?.uncertainBitrateGroups.orEmpty() - plan.uncertainBitrateGroups) {
            event("Bitrate target resubmitted", "A manual setter returned for $group; codec target and output remain unverified.")
        }
        for ((group, evidence) in plan.executedBitrates) {
            val old = previous?.executedBitrates?.get(group)
            if (old?.commandId != evidence.commandId) {
                val reason = plan.independentBitrates[group]?.takeIf { it.commandId == evidence.commandId }?.reason
                    ?: plan.manualBitrates[group]?.takeIf { it.commandId == evidence.commandId }?.reason
                    ?: plan.bitrate?.takeIf { it.commandId == evidence.commandId }?.reason
                event("${evidence.source.lowercase().replaceFirstChar { it.uppercase() }} bitrate command",
                    "Setter returned for ${evidence.targetBps / 1000} kbps; target and receiver unverified." +
                        (reason?.let { " $it" } ?: ""))
            }
            val output = evidence.output
            if (output != null && (old?.commandId != evidence.commandId || old.output == null)) {
                event("Post-command codec window", if (output.frames > 0 && output.bytes > 0)
                    "Codec output observed after the command; target effect and receiver playback remain unverified."
                    else "No codec output in the post-command window; target effect and receiver playback remain unverified.")
            }
        }
        fun failed(id: Long?, result: String, previousResult: String?, label: String) {
            if (id != null && result in setOf("FAILED", "REJECTED", "SUPERSEDED") && result != previousResult)
                event(label, "$result · no successful setter confirmation for this command")
        }
        plan.bitrate?.let { failed(it.commandId, it.result, previous?.bitrate?.takeIf { old -> old.commandId == it.commandId }?.result, "Automatic bitrate") }
        plan.manualBitrates.forEach { (key, value) -> failed(value.commandId, value.result,
            previous?.manualBitrates?.get(key)?.takeIf { it.commandId == value.commandId }?.result, "Manual bitrate") }
        plan.independentBitrates.forEach { (key, value) -> failed(value.commandId, value.result,
            previous?.independentBitrates?.get(key)?.takeIf { it.commandId == value.commandId }?.result, "Automatic bitrate") }
        snapshot = Snapshot(plan, history.toList())
        sink(snapshot)
        onAccepted()
    }
}
