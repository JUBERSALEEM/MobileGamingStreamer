package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator

/** Bounded event history only while an explicit diagnostic recording is active.
 * No endpoints, group IDs, labels, user text, or exception messages are retained.
 * This lock never calls back into the coordinator or recorder (avoids lock inversion). */
internal object AsiDecisionJournal {
    private const val CAPACITY = 128
    data class Event(val atMs: Long, val sequence: Long, val state: String, val thermalRisk: String,
        val networkRisk: String, val previewFps: Int, val groupFps: List<Int>, val groupSlots: List<Int>,
        val bitrateCommandBps: Int?, val bitrateResult: String?, val manualResults: List<String>,
        val rejectedCount: Int, val reason: String)
    private data class Signature(val state: String, val thermal: String, val network: String,
        val preview: Int, val fps: List<Int>, val slots: List<Int>, val bitrate: Int?,
        val bitrateResult: String?, val manual: List<String>, val rejected: Int)
    private val events = java.util.ArrayDeque<Event>(CAPACITY)
    @Volatile private var active = false
    private var previous: Signature? = null
    private var dropped = 0L

    @Synchronized fun start() { events.clear(); dropped = 0; previous = null; active = true }
    @Synchronized fun stop() { active = false }
    @Synchronized fun snapshot(): Pair<List<Event>, Long> = events.toList() to dropped

    fun record(plan: AsiCoordinator.Plan) {
        if (!active) return
        val groups = plan.groups.values.toList()
        val event = Event(plan.atMs, plan.sequence, plan.state.name, plan.thermalRisk.name, plan.networkRisk.name,
            plan.previewFps, groups.map { it.commandedFps }, groups.map { it.commandedSlots },
            plan.bitrate?.commandedBps, plan.bitrate?.result,
            plan.manualBitrates.values.map { it.result }, plan.rejected.size, plan.reason)
        val signature = Signature(event.state, event.thermalRisk, event.networkRisk, event.previewFps,
            event.groupFps, event.groupSlots, event.bitrateCommandBps, event.bitrateResult,
            event.manualResults, event.rejectedCount)
        synchronized(this) {
            if (!active || signature == previous) return
            previous = signature
            if (events.size == CAPACITY) { events.removeFirst(); dropped++ }
            events.addLast(event)
        }
    }
}
