package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 08 (C4) — aggregate workload accounting for the ACTUAL active session.
 *
 * [WorkloadAggregate] reports what the configured outputs *cost*. This component reports
 * what the session is *really doing*, generation- and configuration-fenced:
 *
 *  - every measurement is associated with the destination id, the exact config key,
 *    the encoder generation it was taken at, the timestamp, and the evidence window;
 *  - measurements from retired generations, stale timestamps, mismatched config
 *    keys, or old profiles are rejected (never reported as fresh evidence);
 *  - group pixel work is counted once per **group** (the shared encoder's picture),
 *    and compatible destinations joined to the same group never duplicate it;
 *  - unmeasured groups do not disappear: they contribute their **configured** pixel
 *    rate to the projected workload (conservative), and are flagged explicitly;
 *  - upload demand is reported per destination (video + audio + protocol overhead
 *    + policy margin), never as a bare video-bitrate sum;
 *  - all state is a single bounded pass. Nothing here performs render-thread work.
 *
 * Measurement freshness is NOT decided inside the render loop; the caller (engine /
 * service diagnostics) supplies `nowMs` and current encoder generations, and
 * nothing is ever aged silently.
 */
internal object ActiveWorkloadSummary {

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

    /** How many milliseconds a measurement remains usable (default 30 s). */
    const val DEFAULT_FRESHNESS_MS = 30_000L

    /** Conservative protocol-overhead fraction (RTMP/RTP/MPEG-TS framing and headers). */
    const val PROTOCOL_OVERHEAD_FRACTION = 0.10

    /** Conservative policy-margin fraction applied on top of encoded demand. */
    const val SAFETY_MARGIN_FRACTION = 0.25

    /**
     * One destination's real activity, independent of its saved profile.
     * Every measurement is identity-bound so stale evidence cannot be reused.
     */
    data class Entry(
        val id: String,
        val profile: DestinationProfile?,
        val iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS,
        val state: State = State.UNKNOWN,
        /** FPS actually produced in the window (null = unmeasured). */
        val measuredFps: Int? = null,
        /** Encoder generation the window was taken at (0 = unmeasured/unknown). */
        val encoderGeneration: Long = 0L,
        /** Exact configuration key the window was taken at (empty = unmeasured). */
        val configKey: String = "",
        /** Timestamp the window closed (elapsed-realtime ms). */
        val measuredAtMs: Long = -1L,
        /** Duration of the evidence window in ms (must be > 0 to be usable). */
        val windowMs: Long = 0L,
        /** Present when the destination is in a terminal state for this window. */
        val failure: String? = null
    ) {
        /** The exact config key for the CURRENT configured profile of this entry. */
        fun expectedConfigKey(): String? = profile?.let { configKeyOf(it) }

        /**
         * True when this entry carries fresh, usable measurement evidence that
         * matches the CURRENT configuration and CURRENT encoder generation.
         * Anything else (stale timestamp, stale generation, mismatched key,
         * missing window) is rejected — never reported as fresh evidence.
         */
        fun hasFreshEvidence(nowMs: Long, freshnessMs: Long = DEFAULT_FRESHNESS_MS, expectedGeneration: Long = 0L): Boolean {
            if (profile == null) return false
            if (measuredFps == null || measuredFps!! <= 0) return false
            if (encoderGeneration <= 0L) return false
            if (expectedGeneration > 0L && encoderGeneration != expectedGeneration) return false
            val expectedKey = expectedConfigKey() ?: return false
            if (configKey != expectedKey) return false
            if (measuredAtMs < 0L) return false
            if (nowMs < 0L) return false
            if (nowMs - measuredAtMs > freshnessMs) return false
            if (windowMs <= 0L) return false
            return true
        }

        val isHealthy: Boolean get() = state == State.LOCAL_PROGRESS || state == State.SUSTAINED
        val isDegraded: Boolean get() = state == State.PRESSURED || state == State.FAILED
        val isObserving: Boolean get() = state == State.OBSERVING

        companion object {
            /**
             * The exact config key an entry's evidence was taken at for [profile].
             * The SAME transformation the [Entry] guard applies, so they cannot drift.
             */
            fun configKeyOf(profile: DestinationProfile): String {
                val (w, h) = profile.dimensions()
                return DeviceCapabilityQualification.configKey(w, h, DestinationProfileRules.snapFps(profile.fps))
            }

            /**
             * Create a fresh measurement whose identity matches [profile].
             * [configKey] is only overridden for tests/retired-config evidence.
             */
            fun fresh(
                id: String,
                profile: DestinationProfile?,
                fps: Int,
                state: State,
                generation: Long = 1L,
                atMs: Long,
                windowMs: Long,
                configKey: String? = null
            ): Entry = Entry(
                id = id,
                profile = profile,
                iframeSeconds = EncoderConfig.DEFAULT_IFRAME_SECONDS,
                state = state,
                measuredFps = fps,
                encoderGeneration = generation,
                configKey = configKey ?: (profile?.let { configKeyOf(it) } ?: ""),
                measuredAtMs = atMs,
                windowMs = windowMs
            )
        }
    }

    /** One group's workload. The representative profile IS the configured group picture. */
    data class GroupWorkload(
        val id: String,
        val key: EncoderGroupPlan.Key,
        val members: List<String>,
        val representative: DestinationProfile?,
        val width: Int,
        val height: Int,
        val snappedFps: Int,
        /** One configured pixel rate for the shared encoder, never per-member. */
        val configuredPixelsPerSecond: Long,
        /** Leader's fresh measured FPS; null when unmeasured. */
        val measuredFps: Int?,
        /** True when the leader carries fresh evidence for the group. */
        val freshMeasurement: Boolean,
        /** Worst aggregate state across members (no fabricated healthy claim). */
        val state: State
    ) {
        val measuredPixelsPerSecond: Long? get() = measuredFps?.let { w -> w.toLong() * width * height }
        val isHealthy: Boolean get() = state == State.LOCAL_PROGRESS || state == State.SUSTAINED
    }

    /** Full upload demand for one destination or a set of destinations. */
    data class UploadDemand(
        val videoKbps: Long,
        val audioKbps: Long,
        val protocolOverheadKbps: Long,
        val safetyMarginKbps: Long,
        val totalKbps: Long,
        /** Measured transport throughput if available; null = not observed, never fabricated. */
        val measuredThroughputKbps: Long? = null
    ) {
        companion object {
            /** Per-destination upload demand, including audio and policy margin. */
            fun forDestination(
                profile: DestinationProfile,
                safetyMarginFraction: Double = SAFETY_MARGIN_FRACTION,
                overheadFraction: Double = PROTOCOL_OVERHEAD_FRACTION
            ): UploadDemand {
                val video = profile.effectiveVideoBitrateKbps().toLong()
                val audio = profile.audioBitrateKbps.toLong()
                val overhead = ((video + audio) * overheadFraction).toLong()
                val margin = ((video + audio + overhead) * safetyMarginFraction).toLong()
                return UploadDemand(video, audio, overhead, margin, video + audio + overhead + margin)
            }
            /** Sum of per-destination demands. Nothing is shared here. */
            fun sum(perDestination: List<UploadDemand>): UploadDemand {
                val measured = perDestination.filter { it.measuredThroughputKbps != null }.map { it.measuredThroughputKbps!! }
                return UploadDemand(
                    videoKbps = perDestination.sumOf { it.videoKbps },
                    audioKbps = perDestination.sumOf { it.audioKbps },
                    protocolOverheadKbps = perDestination.sumOf { it.protocolOverheadKbps },
                    safetyMarginKbps = perDestination.sumOf { it.safetyMarginKbps },
                    totalKbps = perDestination.sumOf { it.totalKbps },
                    measuredThroughputKbps = measured.takeIf { it.isNotEmpty() }?.sum()
                )
            }
        }
    }

    data class Summary(
        /** True when more than one encoder group exists. */
        val independent: Boolean,
        val groupCount: Int,
        val groups: List<GroupWorkload>,
        /** Sum over groups of configured pixel rate — the projected encoder work. */
        val configuredEncodedPixelsPerSecond: Long,
        /** Sum over groups of fresh-measured pixel rate; null when ANY group is unmeasured. */
        val freshMeasuredEncodedPixelsPerSecond: Long?,
        /** Every destination's total upload demand (video + audio + overhead + margin). */
        val upload: UploadDemand,
        val destinationCount: Int,
        val measuredCount: Int,
        val freshHealthyCount: Int,
        val unmeasuredCount: Int,
        val pressuredCount: Int,
        val observingCount: Int,
        val failedCount: Int,
        val unknownCount: Int,
        /** True when every entry carries a profile and id. */
        val isComplete: Boolean
    )

    /**
     * The exact encoder identity of the group a proposed member joins, or null when it starts a new group.
     * Uses the identical [EncoderGroupPlan] key the engine uses — one definition of compatibility.
     */
    fun proposedGroupKey(proposed: DestinationProfile, iframeSeconds: Int): EncoderGroupPlan.Key =
        EncoderGroupPlan.key(EncoderGroupPlan.Member("proposed", proposed, iframeSeconds))

    /** Find the group a proposed destination joins (exact-key match), or null. */
    fun matchingGroup(summary: Summary, proposed: DestinationProfile, iframeSeconds: Int): GroupWorkload? {
        val proposedKey = proposedGroupKey(proposed, iframeSeconds)
        return summary.groups.firstOrNull { it.key == proposedKey }
    }

    /**
     * Incremental encoder pixel cost of adding [proposed]:
     * zero when it can share an existing live-compatible group;
     * full pixel rate when it starts a new encoder group.
     */
    fun incrementalEncoderPixelsPerSecond(summary: Summary, proposed: DestinationProfile,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS): Incremental {
        val matching = matchingGroup(summary, proposed, iframeSeconds)
        val (w, h) = proposed.dimensions()
        val snappedFps = DestinationProfileRules.snapFps(proposed.fps)
        val full = w.toLong() * h * snappedFps
        return if (matching != null) Incremental(matching.id, 0L, matching.key, false)
        else Incremental(null, full, proposedGroupKey(proposed, iframeSeconds), true)
    }

    data class Incremental(
        val matchedGroupId: String?,
        val incrementalPixelsPerSecond: Long,
        val proposedKey: EncoderGroupPlan.Key,
        val requiresNewEncoder: Boolean
    )

    /**
     * Compute the summary for [entries].
     *
     * @param nowMs reference timestamp (elapsed-realtime ms) used to reject stale measurements.
     * @param freshnessMs max age of a measurement to count as usable.
     * @param currentGenerations live encoder generations per destination id (missing = not verified).
     */
    fun summarize(
        entries: List<Entry>,
        nowMs: Long = -1L,
        freshnessMs: Long = DEFAULT_FRESHNESS_MS,
        currentGenerations: Map<String, Long> = emptyMap()
    ): Summary {
        val active = entries.filter { it.id.isNotBlank() && it.profile != null }
        val members = active.map {
            EncoderGroupPlan.Member(it.id, it.profile!!, it.iframeSeconds)
        }
        val groups = members.groupBy { EncoderGroupPlan.key(it) }.values.toList()

        val groupWorkloads = groups.map { groupMembers ->
            val rep = groupMembers.first().profile!!
            val (w, h) = rep.dimensions()
            val fps = DestinationProfileRules.snapFps(rep.fps)
            val key = EncoderGroupPlan.key(groupMembers.first())
            // Leader evidence: the group's leader reports health for the shared codec.
            val leaderEntry = active.firstOrNull { it.id == groupMembers.first().id }
            val leaderGen = currentGenerations[leaderEntry?.id] ?: 0L
            val leaderValid = leaderEntry?.hasFreshEvidence(nowMs, freshnessMs, leaderGen) == true
            val measuredFps = if (leaderValid) leaderEntry!!.measuredFps else null

            // Group state is the WORST across members, with STALE evidence
            // counting as UNKNOWN — no fabricated healthy claim.
            val states = groupMembers.mapNotNull { m -> active.firstOrNull { it.id == m.id } }
                .map { member ->
                    val gen = currentGenerations[member.id] ?: 0L
                    if (!member.hasFreshEvidence(nowMs, freshnessMs, gen)) {
                        State.UNKNOWN
                    } else {
                        when (member.state) {
                            State.FAILED -> State.FAILED
                            State.PRESSURED -> State.PRESSURED
                            State.LOCAL_PROGRESS, State.SUSTAINED -> State.LOCAL_PROGRESS
                            State.OBSERVING -> State.OBSERVING
                            else -> State.UNKNOWN
                        }
                    }
                }
            val groupState: State = when {
                states.any { it == State.FAILED } -> State.FAILED
                states.any { it == State.PRESSURED } -> State.PRESSURED
                states.any { it == State.UNKNOWN } -> State.UNKNOWN
                states.all { it == State.LOCAL_PROGRESS } -> State.LOCAL_PROGRESS
                states.any { it == State.OBSERVING } -> State.OBSERVING
                else -> State.UNKNOWN
            }

            GroupWorkload(
                id = groupMembers.first().id,
                key = key,
                members = groupMembers.map { it.id },
                representative = rep,
                width = w,
                height = h,
                snappedFps = fps,
                configuredPixelsPerSecond = w.toLong() * h * fps,
                measuredFps = measuredFps,
                freshMeasurement = leaderValid,
                state = groupState
            )
        }.sortedBy { it.id }

        // Healthy groups only: degraded/pressured/failed groups are not trustworthy evidence,
        // so they do not count toward the measured aggregate.
        val freshGroups = groupWorkloads.filter { it.freshMeasurement && it.isHealthy }
        val freshMeasuredPixels: Long? =
            if (freshGroups.isEmpty() || freshGroups.size < groupWorkloads.size) null
            else freshGroups.sumOf { it.measuredPixelsPerSecond!! }

        val uploads = active.map { it.profile?.let { p -> UploadDemand.forDestination(p) } ?: UploadDemand(0, 0, 0, 0, 0) }
        val upload = UploadDemand.sum(uploads)

        return Summary(
            independent = groups.size > 1,
            groupCount = groups.size,
            groups = groupWorkloads,
            configuredEncodedPixelsPerSecond = groupWorkloads.sumOf { it.configuredPixelsPerSecond },
            freshMeasuredEncodedPixelsPerSecond = freshMeasuredPixels,
            upload = upload,
            destinationCount = active.size,
            measuredCount = active.count { it.hasFreshEvidence(nowMs, freshnessMs, currentGenerations[it.id] ?: 0L) },
            freshHealthyCount = active.count { it.hasFreshEvidence(nowMs, freshnessMs, currentGenerations[it.id] ?: 0L) && it.isHealthy },
            unmeasuredCount = active.count { !it.hasFreshEvidence(nowMs, freshnessMs, currentGenerations[it.id] ?: 0L) },
            pressuredCount = active.count { it.state == State.PRESSURED },
            observingCount = active.count { it.state == State.OBSERVING },
            failedCount = active.count { it.state == State.FAILED },
            unknownCount = active.count { !it.hasFreshEvidence(nowMs, freshnessMs, currentGenerations[it.id] ?: 0L) || it.state == State.UNKNOWN },
            isComplete = active.size == entries.size
        )
    }

    /**
     * Explicit recalculation the render owner performs on join/leave/profile change/
     * recovery. Bounded: the session keeps exactly one entry per destination id (the
     * live set is bounded by the engine's output limit), so memory is O(destinations),
     * never O(events). No measurement/policy happens here — this only reports.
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
        fun update(entries: List<Entry>, nowMs: Long = -1L, freshnessMs: Long = DEFAULT_FRESHNESS_MS,
                   currentGenerations: Map<String, Long> = emptyMap()): Pair<Summary, Change> {
            val newById = entries.associateBy { it.id }
            val added = newById.keys - lastById.keys
            val removed = lastById.keys - newById.keys
            val profileChanged = newById.keys.filter { id ->
                lastById[id]?.profile?.let { it != newById[id]?.profile } == true
            }
            val stateChanged = newById.keys.filter { id ->
                lastById[id]?.let { it.state != newById[id]?.state || it.measuredFps != newById[id]?.measuredFps ||
                    it.encoderGeneration != newById[id]?.encoderGeneration } == true
            }
            lastById = newById
            val new = summarize(entries, nowMs, freshnessMs, currentGenerations)
            val change = Change(added.toList(), removed.toList(), profileChanged.toList(), stateChanged.toList())
            last = new
            return last to change
        }

        val summary: Summary get() = last
    }
}
