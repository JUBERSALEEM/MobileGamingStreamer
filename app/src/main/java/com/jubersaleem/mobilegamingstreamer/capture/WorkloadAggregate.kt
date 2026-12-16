package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Aggregate workload view for the Phase 3/5 measurement pipeline (audit T06).
 *
 * Pure Kotlin so the exact aggregation is unit-tested without Android or the device.
 * This is an OBSERVATIONAL metric only: it reports what the configured outputs cost;
 * it never changes resolution, bitrate, FPS, grouping or any streaming behaviour.
 *
 * The costs are deliberately kept distinct, matching the audit:
 *  - **Encoded pixel rate** is per ENCODER GROUP. A shared encoder produces one picture,
 *    so every destination in a group pays the group's pixel rate once, not N times. Two
 *    independent 1440p60 outputs are 16x the encoded pixel rate of one 720p30 — and that
 *    ratio is the number that matters, not a watt estimate.
 *  - **Uplink** is per DESTINATION and is the plain video-bitrate sum (each RTMP client
 *    uploads independently). The full per-destination demand — video + audio + protocol
 *    overhead + policy margin — lives in [Summary.upload] ([ActiveWorkloadSummary.UploadDemand]),
 *    so callers see the whole network requirement, not a bare video sum.
 *
 * Reporting both makes an aggregate workload visible instead of letting it operate silently.
 */
internal object WorkloadAggregate {
    data class GroupWorkload(
        val members: List<String>,
        /** One representative profile: all members of a group render/encode identically. */
        val representative: DestinationProfile,
        val width: Int,
        val height: Int,
        val snappedFps: Int,
        /** Encoded pixels per second this group's single encoder must produce. */
        val encodedPixelsPerSecond: Long
    )

    data class Summary(
        /** True when at least two encoder groups exist (i.e. independent encoders). */
        val independent: Boolean,
        /** Number of distinct video encoder groups (shared encoders collapse into one). */
        val groupCount: Int,
        /** Per-group encoded pixel work (summed across groups = total encoded pixel rate). */
        val groups: List<GroupWorkload>,
        /** Sum of every group's encoded pixel rate — the aggregate encode work. */
        val aggregateEncodedPixelsPerSecond: Long,
        /** Sum of every destination's effective video bitrate (each uploads independently). */
        val aggregateUplinkKbps: Long,
        /** Destination count actually contributing (non-null profile). */
        val destinationCount: Int,
        /**
         * Full per-destination upload demand (video + audio + protocol overhead + safety
         * margin). Each destination uploads independently, so this is what the network must carry.
         */
        val upload: ActiveWorkloadSummary.UploadDemand,
        /** Fresh-measured pixel rate; null when no group carries trustworthy evidence. */
        val freshMeasuredEncodedPixelsPerSecond: Long? = null,
        /** Honest freshness marker for the measurement claim (never implied by order of fields). */
        val measurementFreshness: String = "UNKNOWN"
    )

    /** Configured cost for destinations that can still publish or reconnect.
     * This is not measured traffic and does not prove an allocated encoder exists. */
    data class EligibleDestination(val id: String, val profile: DestinationProfile?, val eligible: Boolean)

    fun summarizeEligible(entries: List<EligibleDestination>): Summary = summarize(
        entries.filter { it.eligible }.map { it.id to it.profile }
    )

    /**
     * Build the aggregate workload summary for [profiles], keyed by destination id.
     * Profiles with a null id or null profile are ignored (they contribute no workload).
     */
    fun summarize(entries: List<Pair<String?, DestinationProfile?>>): Summary {
        val active = entries.filter { it.first != null && it.second != null }
        val members = active.map { EncoderGroupPlan.Member(it.first!!, it.second!!, EncoderConfig.DEFAULT_IFRAME_SECONDS) }
        val groups = EncoderGroupPlan.groups(members)
        val groupWorkloads = groups.map { group ->
            val rep = group.first().profile
            val (w, h) = rep.dimensions()
            val fps = DestinationProfileRules.snapFps(rep.fps)
            GroupWorkload(
                members = group.map { it.id },
                representative = rep,
                width = w,
                height = h,
                snappedFps = fps,
                encodedPixelsPerSecond = (w.toLong() * h) * fps
            )
        }
        val aggregatePixels = groupWorkloads.sumOf { it.encodedPixelsPerSecond }
        val aggregateUplink = active.sumOf { it.second!!.effectiveVideoBitrateKbps().toLong() }
        val upload = ActiveWorkloadSummary.UploadDemand.sum(
            active.map { ActiveWorkloadSummary.UploadDemand.forDestination(it.second!!) })
        return Summary(
            independent = groups.size > 1,
            groupCount = groups.size,
            groups = groupWorkloads,
            aggregateEncodedPixelsPerSecond = aggregatePixels,
            aggregateUplinkKbps = aggregateUplink,
            destinationCount = active.size,
            upload = upload,
            freshMeasuredEncodedPixelsPerSecond = null,
            measurementFreshness = "CONFIGURED_ONLY"
        )
    }

    /** Build an honest live aggregate from the real engine's publication. */
    fun fromLive(live: ActiveWorkloadSummary.Summary): Summary {
        val groups = live.groups.map { group ->
            GroupWorkload(
                members = group.members,
                representative = group.representative!!,
                width = group.width,
                height = group.height,
                snappedFps = group.snappedFps,
                encodedPixelsPerSecond = group.configuredPixelsPerSecond
            )
        }
        // Same per-destination video-bitrate semantics as the configured path;
        // the full per-destination demand (audio + overhead + margin) stays in [upload].
        val aggregateUplink = live.groups.sumOf { group ->
            val rep = group.representative ?: return@sumOf 0L
            group.members.size.toLong() * rep.effectiveVideoBitrateKbps().toLong()
        }
        return Summary(
            independent = live.independent,
            groupCount = live.groupCount,
            groups = groups,
            aggregateEncodedPixelsPerSecond = live.configuredEncodedPixelsPerSecond,
            aggregateUplinkKbps = aggregateUplink,
            destinationCount = live.destinationCount,
            upload = live.upload,
            freshMeasuredEncodedPixelsPerSecond = live.freshMeasuredEncodedPixelsPerSecond,
            measurementFreshness = if (live.freshMeasuredEncodedPixelsPerSecond != null) "FRESH" else "UNKNOWN"
        )
    }
}
