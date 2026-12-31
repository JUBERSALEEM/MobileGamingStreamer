package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Pure application logic for the ONE Smart Auto advisory surface: how a decision
 * tightens the viewable actuation surfaces. Every rule is a clamp — nothing here
 * ever RAISES a limit above what the existing plan already decided, so an advisory
 * can never accidentally loosen the stream.
 *
 * Bounded, allocation-light, no OS access.
 */
internal object SmartAutoAdvisory {

    /** The preview FPS cap actually applied: never looser than the plan-chosen cap. */
    fun previewCap(planPreviewFps: Int, decision: RuntimeAdaptationCoordinator.Decision?): Int {
        if (decision == null) return planPreviewFps
        val advisoryCap = decision.previewCapFps.coerceIn(1, 120)
        return minOf(planPreviewFps, advisoryCap)
    }

    /** Session-scoped cap for published encoded FPS caps. Null = leave caps untouched. */
    fun encodedCap(decision: RuntimeAdaptationCoordinator.Decision?): Int? =
        decision?.encodedCapFps?.coerceIn(1, 120)

    /** Optional work is off when anything in the decision says it is off. */
    fun optionalWorkOff(decision: RuntimeAdaptationCoordinator.Decision?): Boolean =
        decision?.optionalWorkOff == true

    /** Scene effects render only while optional work is on. */
    fun sceneEffectsAllowed(decision: RuntimeAdaptationCoordinator.Decision?): Boolean =
        !optionalWorkOff(decision)

    /** True only when advisory evidence is session-fenced; callers must hold, never act. */
    fun sessionStale(decision: RuntimeAdaptationCoordinator.Decision?): Boolean =
        decision?.evidence?.sessionStale == true || decision == null

    /** Round-trip every advisory decision into the telemetry line. */
    fun summaryLine(decision: RuntimeAdaptationCoordinator.Decision): String =
        "action=${decision.action} preview_cap=${decision.previewCapFps} " +
            "encoded_cap=${decision.encodedCapFps ?: "none"} optional_off=${decision.optionalWorkOff}"
}
