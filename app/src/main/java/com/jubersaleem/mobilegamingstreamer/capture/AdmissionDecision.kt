package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 08 (C5) — explainable workload admission for a proposed destination.
 *
 * [EncoderWorkloadAdmission] answers the startup question ("can this batch of
 * encoders be assigned on a real device?"). This component answers the live
 * question: given the **existing** workload and a **proposed** destination,
 * what should the session do — and why.
 *
 * Verdicts are deliberately NOT a merged "is it supported?" bit:
 *  - `ADMITTED_VERIFIED` — every active destination is measured and converged,
 *    and the projection fits the known capacity. Verified, but never a promise
 *    of receiver quality.
 *  - `ADMITTED_UNVERIFIED` — the existing aggregate is not fully measured;
 *    the destination may be added, but nothing is verified.
 *  - `CONSERVATIVE_ALTERNATIVE` — the projection exceeds the known capacity;
 *    a lower rung is *suggested*. This is never an automatic lowering: the
 *    saved profile is unchanged and the user/operator decides.
 *  - `TEMPORARILY_REFUSED` — thermal/memory risk is active or no safe
 *    alternative exists; the session may resume once conditions clear.
 *  - `UNSUPPORTED` — the proposed profile is not a valid streaming setting
 *    (bad ladder rung), never promised.
 *
 * A proposed destination is never described as runtime-proven from its
 * advertisement, and a saved profile is never silently rewritten.
 */
object AdmissionDecision {

    enum class Verdict {
        ADMITTED_VERIFIED,
        ADMITTED_UNVERIFIED,
        CONSERVATIVE_ALTERNATIVE,
        TEMPORARILY_REFUSED,
        UNSUPPORTED
    }

    /** Known-capacity context for one decision. */
    data class Capacity(
        /** Encoded pixels/s budget for the session; null = unmeasured (conservative). */
        val encodedPixelsPerSecond: Long? = null,
        /** Total uplink budget in kbps; null = unmeasured. */
        val uplinkKbps: Long? = null,
        /** False when thermal/memory risk forbids new work right now. */
        val thermalMemorySafe: Boolean = true
    )

    data class Decision(
        val verdict: Verdict,
        val reason: String,
        /** Suggested rung (NOT applied); null unless CONSERVATIVE_ALTERNATIVE. */
        val suggested: DestinationProfile? = null
    )

    /**
     * Evaluate [proposed] against [existing]. [existing] comes from
     * [ActiveWorkloadSummary]; [capacity] is injected (null-safe).
     */
    fun evaluate(
        existing: ActiveWorkloadSummary.Summary,
        proposed: DestinationProfile,
        capacity: Capacity = Capacity()
    ): Decision {
        require(proposed.fps > 0 && proposed.quality.isNotBlank()) { "Proposed profile is not a valid streaming setting" }

        val validation = DestinationProfileRules.validate(proposed)
        if (validation != null) {
            return Decision(Verdict.UNSUPPORTED, "Proposed profile is not valid: $validation")
        }

        if (!capacity.thermalMemorySafe) {
            return Decision(
                Verdict.TEMPORARILY_REFUSED,
                "Thermal or memory headroom is not safe right now; await safe conditions — the saved profile is unchanged."
            )
        }

        val snappedFps = DestinationProfileRules.snapFps(proposed.fps)
        val (w, h) = proposed.dimensions()
        if (w <= 0 || h <= 0) {
            return Decision(Verdict.UNSUPPORTED, "Proposed profile is not a valid streaming setting for Smart Auto.")
        }

        val proposedPixels = w.toLong() * h * snappedFps
        val proposedUplink = proposed.effectiveVideoBitrateKbps().toLong()

        // Existing aggregate first: a verified, fully-measured session is eligible-verified.
        if (existing.isComplete && existing.unmeasuredCount == 0 &&
            existing.measuredEncodedPixelsPerSecond != null && existing.groupCount > 0) {
            val projectedPixels = existing.measuredEncodedPixelsPerSecond + proposedPixels
            val projectedUplink = existing.aggregateUplinkKbps + proposedUplink
            val capacityFits = when {
                capacity.encodedPixelsPerSecond != null && projectedPixels > capacity.encodedPixelsPerSecond -> false
                capacity.uplinkKbps != null && projectedUplink > capacity.uplinkKbps -> false
                else -> true
            }
            if (capacityFits) {
                return Decision(
                    Verdict.ADMITTED_VERIFIED,
                    "Session is measured and converged (${existing.measuredCount}/${existing.destinationCount} destinations measured); " +
                        "projection fits the known budget. Verified locally; receiver quality is not certified."
                )
            }
            val alternative = conservativeAlternative(proposed)
            return if (alternative != null) {
                Decision(
                    Verdict.CONSERVATIVE_ALTERNATIVE,
                    "Projection exceeds the known capacity ($projectedPixels px/s); suggest ${alternative.quality}${alternative.fps} instead. " +
                        "This is a suggestion, not an automatic lowering — the saved profile is unchanged.",
                    alternative
                )
            } else {
                Decision(
                    Verdict.TEMPORARILY_REFUSED,
                    "Projection exceeds the known capacity ($projectedPixels px/s) and no safe lower rung exists; await capacity to return."
                )
            }
        }

        // Unmeasured aggregate: honest unverified entry; never a verified claim.
        val capacityFits = when {
            capacity.encodedPixelsPerSecond != null &&
                existing.measuredEncodedPixelsPerSecond?.let { it + proposedPixels > capacity.encodedPixelsPerSecond } == true -> false
            capacity.uplinkKbps != null &&
                (existing.aggregateUplinkKbps + proposedUplink > capacity.uplinkKbps) -> false
            else -> true
        }
        if (!capacityFits) {
            val alternative = conservativeAlternative(proposed)
            return if (alternative != null) {
                Decision(
                    Verdict.CONSERVATIVE_ALTERNATIVE,
                    "Existing aggregate is not fully measured and the projection exceeds the known budget; suggest ${alternative.quality}${alternative.fps}. " +
                        "This is a suggestion, not an automatic lowering — the saved profile is unchanged.",
                    alternative
                )
            } else {
                Decision(
                    Verdict.TEMPORARILY_REFUSED,
                    "Existing aggregate is not fully measured and the projection exceeds the known budget; no safe lower rung exists."
                )
            }
        }

        return Decision(
            Verdict.ADMITTED_UNVERIFIED,
            "Session has unmeasured destinations (${existing.unmeasuredCount}/${existing.destinationCount} unmeasured); " +
                "the proposed destination may start, but no quality claim is verified."
        )
    }

    /**
     * The honest first lowering suggestion: drop to 30 fps first (60→30), then
     * to the next-lower resolution rung at the same FPS. Never rewrites the
     * saved profile — the caller decides whether to adopt it.
     */
    fun conservativeAlternative(profile: DestinationProfile): DestinationProfile? {
        if (DestinationProfileRules.snapFps(profile.fps) == 60) {
            return profile.copy(fps = 30)
        }
        val lower = DestinationProfileRules.nextLowerQuality(profile.quality) ?: return null
        return profile.copy(quality = lower)
    }
}
