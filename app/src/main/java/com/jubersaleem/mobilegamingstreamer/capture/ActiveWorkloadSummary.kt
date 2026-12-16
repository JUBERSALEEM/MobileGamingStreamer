package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 08 (C4) — aggregate workload accounting for the ACTUAL active session.
 *
 * [WorkloadAggregate] reports what the configured outputs *cost*; this component
 * reports what the session is *really doing*. The distinction matters for
 * admission and diagnostics: a destination whose profile is saved but whose
 * codec is not observed cannot be summarized as healthy workload, and a
 * degraded or unmeasured destination must not be presented as a known-good one.
 *
 * Contract:
 *  - One deterministic pass over the active destination list (no render-thread
 *    work, no hardware probing, no I/O).
 *  - Actual workload is computed ONLY for destinations with a measurement
 *    stamp (state, measured FPS). Everything else contributes to configured
 *    cost only, and is flagged UNCOVERED.
 *  - Group pixel rate uses the group's representative profile (as in
 *    [WorkloadAggregate]) but reports the measured FPS separately; a group with
 *    no measured member reports `measuredPixelsPerSecond == null` — never a
 *    fabricated number.
 *  - Recalculation happens exactly when the caller passes a new snapshot; a
 *    [Session] helper makes join/leave/profile-change/recovery explicit.
 */
object ActiveWorkloadSummary {

    /** Local measurement truth for one destination. */
    enum class State {
        /** No measurement yet (or stale/non-monotonic); evidence is absent. */
        UNKNOWN,
        /** Counts are observed but have not converged. */
        OBSERVING,
        /** Deficits observed; workload is stressed. */
        PRESSURED,
        /** Counts are healthy and converged; output is local-progress. */
        LOCAL_PROGRESS,
        /** Healthy sustained output for the observation window. */
        SUSTAINED,
        /** The destination's codec or delivery has failed in this window. */
        FAILED
    }

    /** One destination's real activity, independent of its saved profile. */
    data class Entry(
        val id: String,
        val profile: DestinationProfile?,
        val state: State = State.UNKNOWN,
        /** FPS actually encoded at the time of the snapshot (null = unmeasured). */
        val measuredFps: Int? = null,
        /** Present when the destination is in a terminal state for this window. */
        val failure: String? = null
    ) {
        val hasMeasurement: Boolean get() = state != State.UNKNOWN && measuredFps != null && measuredFps!! > 0
        val isHealthy: Boolean get() = state == State.LOCAL_PROGRESS || state == State.SUSTAINED
        val isDegraded: Boolean get() = state == State.PRESSURED || state == State.FAILED
    }

    data class DestinationWorkload(
        val id: String,
        val profile: DestinationProfile?,
        val state: State,
        val measuredFps: Int?,
        /** Configured encoded pixels/s (kept honest even when unmeasured). */
        val configuredPixelsPerSecond: Long,
        /** Measured encoded pixels/s; null when unmeasured. */
        val measuredPixelsPerSecond: Long?,
        val uplinkKbps: Int
    )

    data class GroupWorkload(
        val id: String,
        val members: List<String>,
        val representative: DestinationProfile?,
        /** Width x height of the representative profile (0 when unmeasured). */
        val width: Int,
        val height: Int,
        /** Configured snapped FPS (always present when profile is present). */
        val snappedFps: Int,
        /** Measured FPS of the leader member, or null when no member is measured. */
        val measuredFps: Int?,
        /** One representative configured pixel rate (per group, not per member). */
        val configuredPixelsPerSecond: Long,
        /** Group-level measured pixel rate; null when unmeasured. */
        val measuredPixelsPerSecond: Long?,
        val unmeasured: Boolean
    )

    data class Summary(
        /** True when more than one encoder group exists (independent codecs). */
        val independent: Boolean,
        val groupCount: Int,
        val groups: List<GroupWorkload>,
        /** Sum over groups of configured pixel rate (as configured). */
        val configuredEncodedPixelsPerSecond: Long,
        /** Sum over groups of measured pixel rate; null when ANY group is unmeasured. */
        val measuredEncodedPixelsPerSecond: Long?,
        /** Sum of every destinations' effective video bitrate (each uploads independently). */
        val aggregateUplinkKbps: Long,
        val destinationCount: Int,
        val measuredCount: Int,
        val unmeasuredCount: Int,
        val degradedCount: Int,
        /** True when every destination is accounted for (has a profile). */
        val isComplete: Boolean
    )

    /**
     * Compute the summary for [entries]. Profiles with null id/profile are
     * dropped (they contribute no real workload). Non-finite or mismatched
     * measurement values are never propagated into measured totals.
     */
    fun summarize(entries: List<Entry>): Summary {
        val active = entries.filter { it.id.isNotBlank() && it.profile != null }
        val members = active.map {
            EncoderGroupPlan.Member(it.id, it.profile!!, EncoderConfig.DEFAULT_IFRAME_SECONDS)
        }
        val groups = members.groupBy { EncoderGroupPlan.key(it) }.values.toList()
        val groupWorkloads = groups.map { groupMembers ->
            val rep = groupMembers.first().profile
            val entry = active.firstOrNull { it.id == groupMembers.first().id }
            val (w, h) = rep.dimensions()
            val fps = DestinationProfileRules.snapFps(rep.fps)
            val configuredPixels = w.toLong() * h * fps
            val measured = groupMembers.mapNotNull { m ->
                active.firstOrNull { it.id == m.id }?.takeIf { it.hasMeasurement }
                    ?.let { (it.measuredFps ?: 0) }
            }.firstOrNull()
            GroupWorkload(
                id = groupMembers.first().id,
                members = groupMembers.map { it.id },
                representative = rep,
                width = w,
                height = h,
                snappedFps = fps,
                measuredFps = measured,
                configuredPixelsPerSecond = configuredPixels,
                measuredPixelsPerSecond = measured?.let { it.toLong() * w * h },
                unmeasured = measured == null
            )
        }.sortedBy { it.id }
        val configuredTotal = groupWorkloads.sumOf { it.configuredPixelsPerSecond }
        val measuredGroups = groupWorkloads.filter { !it.unmeasured }
        val measuredTotal: Long? = if (measuredGroups.isEmpty() || measuredGroups.size < groupWorkloads.size) null
            else measuredGroups.sumOf { it.measuredPixelsPerSecond!! }
        val aggregateUplink = active.sumOf { it.profile!!.effectiveVideoBitrateKbps().toLong() }
        val measuredCount = active.count { it.hasMeasurement }
        return Summary(
            independent = groups.size > 1,
            groupCount = groups.size,
            groups = groupWorkloads,
            configuredEncodedPixelsPerSecond = configuredTotal,
            measuredEncodedPixelsPerSecond = measuredTotal,
            aggregateUplinkKbps = aggregateUplink,
            destinationCount = active.size,
            measuredCount = measuredCount,
            unmeasuredCount = active.size - measuredCount,
            degradedCount = active.count { it.isDegraded },
            isComplete = active.size == entries.size
        )
    }

    /**
     * Explicit recalculation the render owner performs on join/leave/profile
     * change/recovery. One cheap pass; the caller performs the expensive work
     * (measurement sampling), this only reports it.
     */
    class Session(private var last: Summary = summarize(emptyList())) {
        data class Change(
            val added: List<String>,
            val removed: List<String>,
            val profileChanged: List<String>,
            val stateChanged: List<String>
        )

        private var lastById: Map<String, Entry> = emptyMap()

        /** Merge [entries], returning the new summary and what changed vs the prior snapshot. */
        fun update(entries: List<Entry>): Pair<Summary, Change> {
            val newById = entries.associateBy { it.id }
            val added = newById.keys - lastById.keys
            val removed = lastById.keys - newById.keys
            val profileChanged = newById.keys.filter { id ->
                lastById[id]?.profile?.let { it != newById[id]?.profile } == true
            }
            val stateChanged = newById.keys.filter { id ->
                lastById[id]?.let { it.state != newById[id]?.state || it.measuredFps != newById[id]?.measuredFps } == true
            }
            lastById = newById
            val new = summarize(entries)
            val change = Change(added.toList(), removed.toList(), profileChanged.toList(), stateChanged.toList())
            last = new
            return last to change
        }

        val summary: Summary get() = last
    }
}
