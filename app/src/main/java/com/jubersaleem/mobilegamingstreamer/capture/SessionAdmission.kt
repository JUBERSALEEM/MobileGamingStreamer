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
 *    described as fully verified — only ADMITTED_UNVERIFIED;
 *  - when the caller supplies honest capacity evidence (qualified encoder
 *    budgets, measured uplink evidence, a known destination bound), a known
 *    excess is named as a conservative alternative — never a fabricated pass.
 *
 * [CapacityContext] carries only REAL, known-quantities. Missing evidence
 * stays null (unknown) — null is never treated as unlimited or safe.
 *
 * A verdict of TEMPORARILY_REFUSED or UNSUPPORTED is a startup refusal.
 * ADMITTED_VERIFIED is unreachable here by construction (no runtime evidence).
 */
internal object SessionAdmission {

    enum class OutcomeReason { INVALID_PROFILE, SAFETY_BLOCKED, VERIFICATION_UNAVAILABLE, FITS_CONFIGURED_BUDGET }

    /**
     * Honest, real capacity evidence for a batch. Null = unknown; never
     * treated as unlimited, never treated as safe.
     *
     * [encodedPixelsPerSecond] — qualified encoder budget (configs PROVEN on this
     * device); null = unknown.
     * [uplinkKbps] — upload budget in kbps; null = unknown.
     * [maxGroups] — max concurrent encoder groups; null = unknown.
     * [maxDestinations] — max destination count (hard bound; null = unknown).
     * [measuredUplinkKbps] — measured live transport throughput across the
     * session (kbps). Evidence about CURRENT measured capacity, not a
     * sustained probe — demand above it is treated as excessive.
     * [qualifiedConfigKeys] — config keys (WxH@fps) the device has PROVEN
     * (init-verified / runtime-proven / sustained); null = unknown.
     * [safety] — explicit safety state; null = derive from [thermalEvidence] / [thermalStatus].
     *            A missing reading stays UNKNOWN, never SAFE.
     */
    data class CapacityContext(
        val encodedPixelsPerSecond: Long? = null,
        val uplinkKbps: Long? = null,
        val maxGroups: Int? = null,
        val maxDestinations: Int? = null,
        val measuredUplinkKbps: Long? = null,
        val qualifiedConfigKeys: Set<String>? = null,
        val safety: AdmissionDecision.SafetyState? = null
    )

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

    /** Bounded pre-start thermal evidence; null fields stay UNKNOWN, never safe. */
    data class ThermalEvidence(
        val thermalStatus: Int? = null,
        /** PowerManager.getThermalHeadroom(10) forecast; null = unreadable. */
        val thermalHeadroom: Float? = null,
        /** Battery temperature in deci-C (proxy, NOT SoC temperature). */
        val batteryTempDeciC: Int? = null,
        val powerSaveMode: Boolean? = null,
        val lowMemory: Boolean? = null
    ) {
        val hasReading: Boolean get() = thermalStatus != null || thermalHeadroom != null ||
            batteryTempDeciC != null || powerSaveMode != null || lowMemory != null
    }

    /**
     * Conservative aggregate ceilings applied ONLY when fresh evidence already
     * reports CONSTRAINED thermal/memory pressure. They are NOT device capability
     * claims and never auto-lower the user's saved profiles: they refuse an
     * oversized batch before any EGL or codec allocation happens.
     * 62,208,000 px/s = one 1920x1080@30 group; 12,000 kbps ≈ one conservative
     * full-demand upload (video + AAC + overhead + margin).
     *
     * Threshold provenance (never claimed as device calibration):
     * - Android API readings: PowerManager.THERMAL_STATUS_* (API 29+) and
     *   getThermalHeadroom(10) (API 30+), isPowerSaveMode(), MemoryInfo.lowMemory,
     *   ActivityManager.isLowRamDevice(). Missing/stale values stay null/UNKNOWN.
     * - Conservative engineering assumptions, NOT calibrated on physical devices:
     *   battery-temperature proxy 430/450/480 deci-C (battery proxy, NOT SoC/CPU),
     *   forecast 0.9/0.95, constrained ceilings above, and the governor's
     *   10 s pressure / 120 s cooldown windows.
     * - Device-calibrated measurements: NONE; require multi-device thermal runs.
     * UNKNOWN thermal evidence is never reported as SAFE; it admits only with an
     * explicit ADMITTED_UNVERIFIED verdict so lower-end devices without a thermal
     * sensor are not refused outright, while runtime governors remain active.
     */
    const val CONSTRAINED_THERMAL_PIXELS_PER_SECOND = 62_208_000L
    const val CONSTRAINED_THERMAL_UPLOAD_KBPS = 12_000L

    /** Map OS thermal status to an honest safety state. 4..6 is critical. */
    fun safetyFrom(thermalStatus: Int?): AdmissionDecision.SafetyState = safetyFrom(ThermalEvidence(thermalStatus))

    /** Map all available pre-start device evidence to one safety state. */
    fun safetyFrom(evidence: ThermalEvidence): AdmissionDecision.SafetyState {
        val status = evidence.thermalStatus
        val hotBattery = evidence.batteryTempDeciC
        val forecast = evidence.thermalHeadroom?.takeIf { it.isFinite() && it >= 0f }
        return when {
            status in 4..6 || hotBattery != null && hotBattery >= 480 ||
                forecast != null && forecast >= 0.95f -> AdmissionDecision.SafetyState.UNSAFE
            status in 2..3 || hotBattery != null && hotBattery >= 430 ||
                forecast != null && forecast >= 0.9f ||
                evidence.powerSaveMode == true || evidence.lowMemory == true ->
                AdmissionDecision.SafetyState.CONSTRAINED
            status in 0..1 -> AdmissionDecision.SafetyState.SAFE
            else -> AdmissionDecision.SafetyState.UNKNOWN
        }
    }

    /**
     * Pre-start admission of [destinations].
     *
     * [thermalStatus] — OS thermal status (null = unreadable → UNKNOWN).
     * [thermalEvidence] — fuller device evidence (forecast, battery proxy, low memory);
     *   when supplied it takes precedence over [thermalStatus].
     * [capacity] — honest capacity evidence; null = nothing known.
     */
    fun evaluate(
        destinations: List<Pair<String, DestinationProfile>>,
        thermalStatus: Int? = null,
        capacity: CapacityContext? = null,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS,
        iframeSecondsByDestination: Map<String, Int> = emptyMap(),
        thermalEvidence: ThermalEvidence? = null
    ): Outcome {
        val capacity = capacity ?: CapacityContext()
        val invalid = destinations.filter { (_, profile) ->
            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.validate(profile) != null
        }.map { it.first }
        val duplicatedIds = destinations.groupBy({ it.first }, { it })
            .filter { (_, ids) -> ids.size > 1 }.keys.toList()

        val safety = capacity.safety ?: safetyFrom(thermalEvidence ?: ThermalEvidence(thermalStatus))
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
                groupCountOf(destinations, iframeSeconds, iframeSecondsByDestination),
                pixelsOf(destinations, iframeSeconds, iframeSecondsByDestination), uploadOf(destinations),
                safetyBlockingIds = destinations.map { it.first })
        }

        val groupCount = groupCountOf(destinations, iframeSeconds, iframeSecondsByDestination)
        val pixels = pixelsOf(destinations, iframeSeconds, iframeSecondsByDestination)
        val upload = uploadOf(destinations)
        if (safety == AdmissionDecision.SafetyState.CONSTRAINED &&
            (pixels > CONSTRAINED_THERMAL_PIXELS_PER_SECOND || upload > CONSTRAINED_THERMAL_UPLOAD_KBPS)
        ) {
            return Outcome(AdmissionDecision.Verdict.TEMPORARILY_REFUSED,
                "Device thermal/memory pressure is CONSTRAINED; this batch needs $pixels px/s and " +
                    "$upload kbps, above the pre-start conservative ceiling of " +
                    "$CONSTRAINED_THERMAL_PIXELS_PER_SECOND px/s and $CONSTRAINED_THERMAL_UPLOAD_KBPS kbps. " +
                    "Let the device cool or choose matching lower-resolution 30 FPS profiles; saved profiles are unchanged.",
                AdmissionDecision.LimitingResource.THERMAL_MEMORY, safety, groupCount, pixels, upload,
                safetyBlockingIds = destinations.map { it.first })
        }
        val qualified = capacity.qualifiedConfigKeys
        val unqualified = qualified?.let { keys ->
            destinations.filter { (_, profile) ->
                val (w, h) = profile.dimensions()
                DeviceCapabilityQualification.configKey(w, h, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(profile.fps)) !in keys
            }.map { it.first }
        } ?: emptyList()
        val excessivePixels = capacity.encodedPixelsPerSecond?.let { pixels > it } == true
        val excessiveUpload = capacity.uplinkKbps?.let { upload > it } == true ||
            capacity.measuredUplinkKbps?.let { upload > it } == true
        val excessiveGroups = capacity.maxGroups?.let { groupCount > it } == true
        val excessiveDestinations = capacity.maxDestinations?.let { destinations.size > it } == true
        val excessive = excessivePixels || excessiveUpload || excessiveGroups || excessiveDestinations

        val limiting = when {
            excessivePixels -> AdmissionDecision.LimitingResource.ENCODER_PIXELS
            excessiveUpload -> AdmissionDecision.LimitingResource.UPLOAD
            excessiveGroups -> AdmissionDecision.LimitingResource.GROUP_COUNT
            excessiveDestinations -> AdmissionDecision.LimitingResource.DESTINATION_COUNT
            else -> AdmissionDecision.LimitingResource.UNKNOWN
        }
        // Verified-worthy only when the batch is fully qualified — pre-start has no
        // runtime evidence, so this can never yield ADMITTED_VERIFIED (unknown stays).
        val unqualifiedReason = if (unqualified.isNotEmpty())
            "; not proven on this device: ${unqualified.joinToString(",")}" else ""
        val verdict = if (excessive) AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE
        else AdmissionDecision.Verdict.ADMITTED_UNVERIFIED
        val reason = when {
            excessive -> "Batch exceeds the configured budget ($pixels px/s, $upload kbps, $groupCount groups, " +
                "${destinations.size} destination(s)); nothing is lowered yet — an alternative requires an explicit user decision." + unqualifiedReason
            safety == AdmissionDecision.SafetyState.CONSTRAINED ->
                "Pre-start admission of ${destinations.size} destination(s): $groupCount group(s), $pixels px/s, $upload kbps upload demand; " +
                    "thermal/memory headroom is constrained — nothing verified." + unqualifiedReason
            safety == AdmissionDecision.SafetyState.UNKNOWN ->
                "Pre-start admission of ${destinations.size} destination(s): $groupCount group(s), $pixels px/s, $upload kbps upload demand; " +
                    "thermal/memory evidence is UNKNOWN — nothing verified." + unqualifiedReason
            else -> "Pre-start admission of ${destinations.size} destination(s): $groupCount group(s), $pixels px/s, $upload kbps upload demand; " +
                "no runtime evidence yet — nothing verified." + unqualifiedReason
        }
        return Outcome(verdict, reason, limiting, safety, groupCount, pixels, upload)
    }

    private fun groupCountOf(
        destinations: List<Pair<String, DestinationProfile>>,
        iframeSeconds: Int,
        iframeSecondsByDestination: Map<String, Int>
    ): Int = EncoderGroupPlan.groups(membersOf(destinations, iframeSeconds, iframeSecondsByDestination)).size

    private fun pixelsOf(
        destinations: List<Pair<String, DestinationProfile>>,
        iframeSeconds: Int,
        iframeSecondsByDestination: Map<String, Int>
    ): Long {
        val members = membersOf(destinations, iframeSeconds, iframeSecondsByDestination)
        val groups = EncoderGroupPlan.groups(members)
        return groups.sumOf { group ->
            val rep = group.first().profile
            val (w, h) = rep.dimensions()
            (w.toLong() * h) * com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(rep.fps)
        }
    }

    private fun membersOf(
        destinations: List<Pair<String, DestinationProfile>>,
        iframeSeconds: Int,
        iframeSecondsByDestination: Map<String, Int>
    ): List<EncoderGroupPlan.Member> = destinations.map { (id, profile) ->
        EncoderGroupPlan.Member(
            id,
            profile,
            EncoderConfig.iframeOrDefault(iframeSecondsByDestination[id] ?: iframeSeconds)
        )
    }

    private fun uploadOf(destinations: List<Pair<String, DestinationProfile>>): Long =
        destinations.sumOf { (_, profile) ->
            ActiveWorkloadSummary.UploadDemand.forDestination(profile).totalKbps
        }
}
