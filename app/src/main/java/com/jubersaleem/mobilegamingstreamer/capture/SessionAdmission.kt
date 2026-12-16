package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/**
 * Part 4 — pre-start admission for the destination-start path.
 *
 * One bounded, deterministic decision for the whole session before any codec,
 * EGL or transport allocation happens. It is NOT a thermal or codec-capacity
 * probe (those stay with the existing device admission); it is the honest
 * RESOURCE-AWARE aggregate:
 *
 *  - every profile in the batch is validated;
 *  - batch pixels, upload demand and group count are projected exactly as the
 *    admission path projects them (shared group paid once);
 *  - thermal/memory safety UNKNOWN is honestly unverified, never assumed safe;
 *  - pre-start there is no runtime evidence, so the session can never be
 *    described as fully verified — only ADMITTED_UNVERIFIED.
 *
 * A verdict of TEMPORARILY_REFUSED or UNSUPPORTED is a startup refusal.
 * ADMITTED_VERIFIED is unreachable here by construction (no runtime evidence).
 */
internal object SessionAdmission {

    enum class OutcomeReason { INVALID_PROFILE, SAFETY_BLOCKED, VERIFICATION_UNAVAILABLE, FITS_CONFIGURED_BUDGET }

    data class Outcome(
        val verdict: AdmissionDecision.Verdict,
        val reason: String,
        val limitingResource: AdmissionDecision.LimitingResource,
        val deviceSafety: AdmissionDecision.SafetyState,
        /** Exact group count projected from the batch (compatible groups share). */
        val groupCount: Int,
        /** Aggregate configured encode work for the batch. */
        val workloadPixelsPerSecond: Long,
        /** Aggregate full upload demand for the batch (video + audio + overhead + margin). */
        val uploadKbps: Long,
        /** Named destinations with invalid profiles, in plan order. */
        val invalidIds: List<String> = emptyList(),
        /** Named destinations named in the reason when safety blocks startup. */
        val safetyBlockingIds: List<String> = emptyList()
    )

    /** Map an OS thermal status to an honest safety state. 4..6 is critical. */
    fun safetyFrom(thermalStatus: Int?): AdmissionDecision.SafetyState = when (thermalStatus) {
        null -> AdmissionDecision.SafetyState.UNKNOWN
        in 4..6 -> AdmissionDecision.SafetyState.UNSAFE
        in 2..3 -> AdmissionDecision.SafetyState.CONSTRAINED
        else -> AdmissionDecision.SafetyState.SAFE
    }

    fun evaluate(
        destinations: List<Pair<String, DestinationProfile>>,
        thermalStatus: Int?,
        capacityPixels: Long? = null,
        capacityUploadKbps: Long? = null,
        maxGroups: Int? = null,
        nowMs: Long = -1L
    ): Outcome {
        val invalid = destinations.filter { (_, profile) ->
            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.validate(profile) != null
        }.map { it.first }
        val duplicatedIds = destinations.groupBy({ it.first }, { it })
            .filter { (_, ids) -> ids.size > 1 }.keys.toList()

        val safety = safetyFrom(thermalStatus)
        if (duplicatedIds.isNotEmpty()) {
            return Outcome(AdmissionDecision.Verdict.UNSUPPORTED,
                "Destination id(s) ${duplicatedIds.joinToString(",")} are duplicated — a destination must start with a unique id; nothing was started.",
                AdmissionDecision.LimitingResource.UNKNOWN, safety, 0, 0L, 0L,
                invalidIds = duplicatedIds)
        }
        if (invalid.isNotEmpty()) {
            return Outcome(AdmissionDecision.Verdict.UNSUPPORTED,
                "Destination profile(s) ${invalid.joinToString(",")} are not valid streaming settings; nothing was started.",
                AdmissionDecision.LimitingResource.UNKNOWN, safety, 0, 0L, 0L,
                invalidIds = invalid)
        }
        if (safety == AdmissionDecision.SafetyState.UNSAFE) {
            return Outcome(AdmissionDecision.Verdict.TEMPORARILY_REFUSED,
                "Thermal/memory headroom is UNSAFE right now; await safe conditions — the saved profile is unchanged.",
                AdmissionDecision.LimitingResource.THERMAL_MEMORY, safety,
                groupCountOf(destinations), pixelsOf(destinations), uploadOf(destinations),
                safetyBlockingIds = destinations.map { it.first })
        }

        val groupCount = groupCountOf(destinations)
        val pixels = pixelsOf(destinations)
        val upload = uploadOf(destinations)
        val excessivePixels = capacityPixels != null && pixels > capacityPixels
        val excessiveUpload = capacityUploadKbps != null && upload > capacityUploadKbps
        val excessiveGroups = maxGroups != null && groupCount > maxGroups
        val excessive = excessivePixels || excessiveUpload || excessiveGroups

        val limiting = when {
            excessivePixels -> AdmissionDecision.LimitingResource.ENCODER_PIXELS
            excessiveUpload -> AdmissionDecision.LimitingResource.UPLOAD
            excessiveGroups -> AdmissionDecision.LimitingResource.GROUP_COUNT
            else -> AdmissionDecision.LimitingResource.UNKNOWN
        }
        val verdict = if (excessive) AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE
        else AdmissionDecision.Verdict.ADMITTED_UNVERIFIED
        val reason = when {
            excessive -> "Batch exceeds the configured budget ($pixels px/s, $upload kbps, $groupCount groups); nothing is lowered yet — " +
                "an alternative requires an explicit user decision."
            else -> "Pre-start admission of ${destinations.size} destination(s): $groupCount group(s), $pixels px/s, $upload kbps upload demand; " +
                "no runtime evidence yet — nothing verified."
        }
        return Outcome(verdict, reason, limiting, safety, groupCount, pixels, upload)
    }

    private fun groupCountOf(destinations: List<Pair<String, DestinationProfile>>): Int {
        val members = destinations.map { (id, profile) ->
            EncoderGroupPlan.Member(id, profile, EncoderConfig.DEFAULT_IFRAME_SECONDS)
        }
        return EncoderGroupPlan.groups(members).size
    }

    private fun pixelsOf(destinations: List<Pair<String, DestinationProfile>>): Long {
        val members = destinations.map { (id, profile) ->
            EncoderGroupPlan.Member(id, profile, EncoderConfig.DEFAULT_IFRAME_SECONDS)
        }
        val groups = EncoderGroupPlan.groups(members)
        return groups.sumOf { group ->
            val rep = group.first().profile
            val (w, h) = rep.dimensions()
            (w.toLong() * h) * com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(rep.fps)
        }
    }

    private fun uploadOf(destinations: List<Pair<String, DestinationProfile>>): Long =
        destinations.sumOf { (_, profile) ->
            ActiveWorkloadSummary.UploadDemand.forDestination(profile).totalKbps
        }
}
