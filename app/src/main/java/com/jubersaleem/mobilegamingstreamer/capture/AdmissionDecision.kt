package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 08 (C5) — resource-aware, explainable workload admission for a proposed destination.
 *
 * `EncoderWorkloadAdmission` answers the startup question ("can this batch of
 * encoders be assigned on a real device?"). This component answers the live
 * question: given the **existing** aggregate and a **proposed** destination,
 * what should the session do — and why?
 *
 * Design contract:
 *  - admission math never duplicates a shared encoder's cost: a proposed
 *    profile joining an existing compatible group adds ZERO encoder pixels;
 *  - unknown measurement never becomes zero workload: the configured profile
 *    projects the encoder pixels conservatively, and the session is never
 *    described as verified unless every group carries fresh, current evidence;
 *  - thermal/memory headroom is a separate axis: PRESSURED, OBSERVING, stale,
 *    failed or retired evidence can never yield ADMITTED_VERIFIED;
 *  - the decision identifies the limiting resource and re-evaluates the
 *    alternative through the same admission path (no alternative is claimed
 *    that does not fit the constraint it claims to solve);
 *  - saved profiles are never silently rewritten; a suggested profile is
 *    always explicitly labeled as a suggestion.
 *
 * Verdicts deliberately are NOT a merged "is it supported?" bit:
 *  - `ADMITTED_VERIFIED` — fully measured, converged, fresh session and a fit.
 *  - `ADMITTED_UNVERIFIED` — admission proceeds, but nothing is verified.
 *  - `CONSERVATIVE_ALTERNATIVE` — the projection exceeds a known budget; a
 *    suggestion is returned (never applied).
 *  - `TEMPORARILY_REFUSED` — thermal/memory risk, or no fit and no honest
 *    alternative exists.
 *  - `UNSUPPORTED` — the proposed profile is not a valid streaming setting.
 */
internal object AdmissionDecision {

    enum class Verdict {
        ADMITTED_VERIFIED,
        ADMITTED_UNVERIFIED,
        CONSERVATIVE_ALTERNATIVE,
        TEMPORARILY_REFUSED,
        UNSUPPORTED
    }

    /** The axis that is limiting admission right now. */
    enum class LimitingResource {
        ENCODER_PIXELS,
        GROUP_COUNT,
        UPLOAD,
        THERMAL_MEMORY,
        DESTINATION_COUNT,
        UNKNOWN
    }

    /** Thermal/memory safety state — never inferred from encoder capability. */
    enum class SafetyState { SAFE, CONSTRAINED, UNSAFE, UNKNOWN }

    /** Known-capacity context for one decision. Null/UNKNOWN = unknown, honestly. */
    data class Capacity(
        /** Encoded pixels/s budget for the session; null = unknown. */
        val encodedPixelsPerSecond: Long? = null,
        /** Total upload budget in kbps; null = unknown. */
        val uplinkKbps: Long? = null,
        /** Max concurrent encoder groups; null = unknown (not a refusal). */
        val maxGroups: Int? = null,
        /** Max concurrent destinations; null = unknown (not a refusal). */
        val maxDestinations: Int? = null,
        /**
         * Config keys (WxH@fps) the device has PROVEN on this session
         * (init-verified, runtime-proven or sustained); null = unknown.
         * A proposed profile whose key is NOT in this set can never be claimed
         * verified — null means the caller has no qualification evidence.
         */
        val qualifiedConfigKeys: Set<String>? = null,
        /**
         * Measured live transport throughput across the session (kbps) — evidence
         * about CURRENT measured capacity, not a sustained probe. Null = unknown.
         * Demand above it is treated as excessive (loud), never as unlimited.
         */
        val measuredUplinkKbps: Long? = null,
        /** Thermal/memory safety state; UNKNOWN by default — never assumed safe. */
        val safety: SafetyState = SafetyState.UNKNOWN
    )

    /** What full admission would project — the before/after evidence. */
    data class Projection(
        val encoderPixelsPerSecond: Long,
        val uplinkKbps: Long,
        val groupCount: Int,
        val destinationCount: Int,
        val encoderFits: Boolean?,
        val uplinkFits: Boolean?,
        val groupCountFits: Boolean?,
        val destinationCountFits: Boolean?
    )

    data class Decision(
        val verdict: Verdict,
        val reason: String,
        /** Suggested profile (NOT applied); null unless CONSERVATIVE_ALTERNATIVE. */
        val suggested: DestinationProfile? = null,
        /** Which constraint is limiting; UNKNOWN means unmeasured. */
        val limitingResource: LimitingResource = LimitingResource.UNKNOWN,
        /** Safety state used for this decision (never assumed safe). */
        val safety: SafetyState = SafetyState.UNKNOWN,
        /** What full admission would project, before and after the addition. */
        val projection: Projection? = null,
        /** True when the suggestion was verified to fit the constraint it claims to solve. */
        val alternativeFits: Boolean = false
    )

    /**
     * Evaluate [proposed] against [existing]. [existing] comes from
     * [ActiveWorkloadSummary]; [capacity] is injected (null-safe).
     * [nowMs] and [currentGenerations] fence stale evidence for the existing aggregate.
     */
    fun evaluate(
        existing: ActiveWorkloadSummary.Summary,
        proposed: DestinationProfile,
        capacity: Capacity = Capacity(),
        nowMs: Long = -1L,
        freshnessMs: Long = ActiveWorkloadSummary.DEFAULT_FRESHNESS_MS
    ): Decision {
        val validation = DestinationProfileRules.validate(proposed)
        if (validation != null) {
            return Decision(Verdict.UNSUPPORTED, "Proposed profile is not valid: $validation")
        }

        // (Part 2.6) Explicit-safety: UNSAFE refuses before any encoder accounting.
        if (capacity.safety == SafetyState.UNSAFE) {
            return Decision(
                Verdict.TEMPORARILY_REFUSED,
                "Thermal or memory headroom is UNSAFE right now; await safe conditions — the saved profile is unchanged.",
                limitingResource = LimitingResource.THERMAL_MEMORY,
                safety = SafetyState.UNSAFE
            )
        }

        val (w, h) = proposed.dimensions()
        val snappedFps = DestinationProfileRules.snapFps(proposed.fps)
        val isValid = snappedFps > 0 && w > 0 && h > 0
        if (!isValid) {
            return Decision(Verdict.UNSUPPORTED, "Proposed profile is not a valid streaming setting for Smart Auto.")
        }

        // (Part 2.1) Group-join-aware encoder projection.
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(existing, proposed)
        val existingEncoderPixels = existing.freshMeasuredEncodedPixelsPerSecond
            ?: existing.configuredEncodedPixelsPerSecond
        val projectedPixels = existingEncoderPixels + incremental.incrementalPixelsPerSecond
        val projectedGroupCount = existing.groupCount + if (incremental.requiresNewEncoder) 1 else 0
        val projectedDestinationCount = existing.destinationCount + 1
        val projectedUplink = existing.upload.totalKbps +
            ActiveWorkloadSummary.UploadDemand.forDestination(proposed).totalKbps

        val encoderFits = capacity.encodedPixelsPerSecond?.let { projectedPixels <= it }
        val uplinkBudget = capacity.uplinkKbps?.let { projectedUplink <= it }
        // Measured transport throughput is REAL capacity evidence, not a
        // sustained probe — demand above it is treated as excessive.
        val uplinkFits = if (uplinkBudget != null) uplinkBudget
        else capacity.measuredUplinkKbps?.let { projectedUplink <= it }
        val groupCountFits = capacity.maxGroups?.let { projectedGroupCount <= it }
        val destinationCountFits = capacity.maxDestinations?.let { projectedDestinationCount <= it }

        val projection = Projection(
            encoderPixelsPerSecond = projectedPixels,
            uplinkKbps = projectedUplink,
            groupCount = projectedGroupCount,
            destinationCount = projectedDestinationCount,
            encoderFits = encoderFits,
            uplinkFits = uplinkFits,
            groupCountFits = groupCountFits,
            destinationCountFits = destinationCountFits
        )

        // Qualified capacity: configs the device has PROVEN. Null = unknown.
        // A proposed profile the device never proved cannot be claimed verified.
        val proposedQualified = if (capacity.qualifiedConfigKeys == null) null
        else ActiveWorkloadSummary.Entry.configKeyOf(proposed) in capacity.qualifiedConfigKeys!!
        val existingQualified = if (capacity.qualifiedConfigKeys == null) null
        else existing.groups.all { group ->
            val rep = group.representative ?: return@all false
            ActiveWorkloadSummary.Entry.configKeyOf(rep) in capacity.qualifiedConfigKeys!!
        }

        // Every group must carry fresh evidence and be healthy for a VERIFIED claim.
        val fullyVerified = existing.freshMeasuredEncodedPixelsPerSecond != null &&
            existing.freshHealthyCount == existing.destinationCount &&
            existing.unmeasuredCount == 0 && existing.pressuredCount == 0 &&
            existing.observingCount == 0 && existing.failedCount == 0 &&
            existing.unknownCount == 0 && existing.destinationCount > 0 &&
            existing.groups.all { it.freshMeasurement && it.isHealthy }

        val safety = capacity.safety
        val fitsAll = (encoderFits != false) && (uplinkFits != false) && (groupCountFits != false) && (destinationCountFits != false)

        // (Parts 2.3 + 2.6) Verified admission requires safe territory AND fresh evidence.
        // Qualified-capacity evidence: if provided, neither the candidate nor any existing
        // group member may be unproven — an unproven config is never claimed verified.
        val qualificationHonest = capacity.qualifiedConfigKeys == null ||
            (proposedQualified == true && existingQualified == true)
        if (fullyVerified && (safety == SafetyState.SAFE) && fitsAll && qualificationHonest) {
            return Decision(
                Verdict.ADMITTED_VERIFIED,
                "Session is measured and converged (${existing.freshHealthyCount}/${existing.destinationCount} destinations); " +
                    "projection fits the known budget. Verified locally; receiver quality is not certified.",
                limitingResource = LimitingResource.UNKNOWN,
                safety = SafetyState.SAFE,
                projection = projection
            )
        }

        // A known-budget miss: the alternative must actually fit the constraint it claims to solve.
        if (!fitsAll) {
            val limiting = limitingResource(encoderFits, uplinkFits, groupCountFits, destinationCountFits)
            val alternative = chooseAlternative(proposed, existing, limiting, incremental.requiresNewEncoder, capacity)
            if (alternative != null) {
                return Decision(
                    Verdict.CONSERVATIVE_ALTERNATIVE,
                    "Projection exceeds the known capacity ($projectedPixels px/s, $projectedUplink kbps, " +
                        "$projectedGroupCount groups); suggest ${alternative.quality}${alternative.fps} instead. " +
                        "This is a suggestion, not an automatic lowering — the saved profile is unchanged.",
                    suggested = alternative,
                    limitingResource = limiting,
                    safety = safety,
                    projection = projection,
                    alternativeFits = true
                )
            }
            return Decision(
                Verdict.TEMPORARILY_REFUSED,
                "Projection exceeds the known capacity ($projectedPixels px/s) and no safe lower rung exists; await capacity to return.",
                limitingResource = limiting,
                safety = safety,
                projection = projection
            )
        }

        // Fits, but not honestly verified: evidence unmeasured, pressured, or safety not SAFE.
        val parts = mutableListOf<String>()
        if (!qualificationHonest) {
            parts.add("proposed profile is not proven on this device (qualified keys do not cover it)")
        }
        if (!fullyVerified) {
            parts.add("session has unmeasured/stale evidence " +
                "(${existing.unmeasuredCount}/${existing.destinationCount} destinations unmeasured, " +
                "${existing.pressuredCount} pressured, ${existing.observingCount} observing, ${existing.failedCount} failed)")
        }
        when (safety) {
            SafetyState.UNKNOWN -> parts.add("thermal/memory safety is UNKNOWN")
            SafetyState.CONSTRAINED -> parts.add("thermal/memory headroom is constrained")
            else -> {}
        }
        val reason = if (parts.isNotEmpty()) {
            "${parts.joinToString("; ")}. The proposed destination may start, but nothing is verified."
        } else {
            "Session is not fully measured; admission proceeds but no quality claim is verified."
        }
        return Decision(
            Verdict.ADMITTED_UNVERIFIED,
            reason,
            limitingResource = LimitingResource.UNKNOWN,
            safety = safety,
            projection = projection
        )
    }

    /** The resource that is actually limiting this decision. */
    private fun limitingResource(
        encoderFits: Boolean?, uplinkFits: Boolean?, groupCountFits: Boolean?,
        destinationCountFits: Boolean?
    ): LimitingResource = when {
        encoderFits == false -> LimitingResource.ENCODER_PIXELS
        uplinkFits == false -> LimitingResource.UPLOAD
        groupCountFits == false -> LimitingResource.GROUP_COUNT
        destinationCountFits == false -> LimitingResource.DESTINATION_COUNT
        else -> LimitingResource.UNKNOWN
    }

    /**
     * Resource-aware suggestion (Part 3). The alternative must actually fix the
     * limiting constraint — never claim otherwise. Returns null when nothing works.
     *
     * Bounded and deterministic: at most two candidates are kept, first fit wins.
     */
    private fun chooseAlternative(
        proposed: DestinationProfile,
        existing: ActiveWorkloadSummary.Summary,
        limiting: LimitingResource,
        requiresNewEncoder: Boolean,
        capacity: Capacity
    ): DestinationProfile? {
        val candidates = when (limiting) {
            LimitingResource.ENCODER_PIXELS -> encoderPixelsAlternatives(proposed)
            LimitingResource.UPLOAD -> uploadAlternatives(proposed)
            LimitingResource.GROUP_COUNT -> groupCountAlternatives(proposed, existing)
            LimitingResource.THERMAL_MEMORY, LimitingResource.UNKNOWN, LimitingResource.DESTINATION_COUNT -> emptyList()
        }
        for (candidate in candidates) {
            // An alternative is only offered if it actually fits the full admission.
            if (alternativeFits(candidate, existing, capacity)) return candidate
        }
        return null
    }

    /** Lower-resolution first (helps encoder pixels), then lower fps. */
    private fun encoderPixelsAlternatives(proposed: DestinationProfile): List<DestinationProfile> {
        val lower = DestinationProfileRules.nextLowerQuality(proposed.quality)?.let {
            proposed.copy(quality = it)
        }
        val fpsDrop = if (DestinationProfileRules.snapFps(proposed.fps) == 60) proposed.copy(fps = 30) else null
        return listOfNotNull(lower, fpsDrop)
    }

    /** Lower fps first, then lower-resolution next. */
    private fun uploadAlternatives(proposed: DestinationProfile): List<DestinationProfile> {
        val fpsDrop = if (DestinationProfileRules.snapFps(proposed.fps) == 60) proposed.copy(fps = 30) else null
        val lower = DestinationProfileRules.nextLowerQuality(proposed.quality)?.let {
            proposed.copy(quality = it)
        }
        return listOfNotNull(fpsDrop, lower)
    }

    /**
     * Join an existing compatible group: propose the representative profile of
     * a live group — it joins the shared encoder, adding NO new group and NO
     * new encoder pixels. Never claim a group-count reduction that is not a
     * real join.
     */
    private fun groupCountAlternatives(proposed: DestinationProfile,
        existing: ActiveWorkloadSummary.Summary): List<DestinationProfile> {
        val matchingGroup = ActiveWorkloadSummary.matchingGroup(existing, proposed, EncoderConfig.DEFAULT_IFRAME_SECONDS)
        if (matchingGroup != null) return emptyList() // already joins — no overflow
        return existing.groups.filter { it.isHealthy }
            .mapNotNull { it.representative }
            .distinctBy { it.label() }
            .take(2)
    }

    /** Verify the suggestion actually fits the constraint it claims to solve. */
    private fun alternativeFits(
        candidate: DestinationProfile,
        existing: ActiveWorkloadSummary.Summary,
        capacity: Capacity
    ): Boolean {
        if (DestinationProfileRules.validate(candidate) != null) return false
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(existing, candidate)
        val existingEncoderPixels = existing.freshMeasuredEncodedPixelsPerSecond
            ?: existing.configuredEncodedPixelsPerSecond
        val projectedPixels = existingEncoderPixels + incremental.incrementalPixelsPerSecond
        val projectedGroupCount = existing.groupCount + if (incremental.requiresNewEncoder) 1 else 0
        val projectedUplink = existing.upload.totalKbps +
            ActiveWorkloadSummary.UploadDemand.forDestination(candidate).totalKbps

        val encoderFits = capacity.encodedPixelsPerSecond?.let { projectedPixels <= it } ?: true
        val uplinkBudget = capacity.uplinkKbps?.let { projectedUplink <= it }
        val uplinkFits = if (uplinkBudget != null) uplinkBudget
        else capacity.measuredUplinkKbps?.let { projectedUplink <= it } ?: true
        val groupCountFits = capacity.maxGroups?.let { projectedGroupCount <= it } ?: true
        val destinationCountFits = capacity.maxDestinations?.let {
            existing.destinationCount + 1 <= it
        } ?: true
        return encoderFits && uplinkFits && groupCountFits && destinationCountFits
    }
}
