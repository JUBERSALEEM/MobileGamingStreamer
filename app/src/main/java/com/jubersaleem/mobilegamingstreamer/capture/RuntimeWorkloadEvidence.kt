package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner assessment of a single encoder's current workload, not a device
 * certification. Counts are local handoffs and codec access units, not game FPS
 * or receiver frames. Sparse/static input, rate changes, resets and gaps are unknown. */
internal class RuntimeWorkloadEvidence {
    enum class State { UNKNOWN, OBSERVING, PRESSURED, LOCAL_PROGRESS, OBSERVED_SUSTAINED }
    data class Counts(val offered: Long, val submitted: Long, val encoded: Long,
        /** Successful local presentation, which may be to an intermediate surface. */
        val presented: Long = submitted)
    enum class Indication { HANDOFF_DEFICIT, PRESENTATION_DEFICIT, ENCODER_OUTPUT_DEFICIT }
    data class Assessment(val state: State, val detail: String, val indications: Set<Indication> = emptySet()) {
        // Local progress permits ASI's separately gated gradual recovery; it is
        // explicitly not a sustained qualification for an intermediate surface.
        val recoveryClear get() = state == State.OBSERVED_SUSTAINED || state == State.LOCAL_PROGRESS
        val pressured get() = state == State.PRESSURED
    }
    private var previous: Counts? = null
    private var at: Long? = null
    private var fps = 0
    private var directPresentation: Boolean? = null
    private var goodMs = 0L
    private var badMs = 0L
    private var badIndications: Set<Indication> = emptySet()
    private var diagnosisMs = 0L

    fun sample(now: Long, targetFps: Int, counts: Counts, captureHealthy: Boolean,
        directToCodec: Boolean = true): Assessment {
        val old = previous; val oldAt = at
        if (now < 0 || targetFps <= 0 || counts.offered < 0 || counts.submitted < 0 || counts.encoded < 0 || counts.presented < 0)
            return reset("Invalid counters")
        if (oldAt != null && now <= oldAt) return reset("Non-monotonic clock")
        val duration = if (oldAt == null) 0 else now - oldAt
        previous = counts; at = now
        if (old == null || duration > 5_000 || targetFps != fps || directPresentation != directToCodec || !captureHealthy ||
            counts.offered < old.offered || counts.submitted < old.submitted || counts.encoded < old.encoded ||
            counts.presented < old.presented) {
            fps = targetFps; directPresentation = directToCodec; goodMs = 0; badMs = 0; badIndications = emptySet(); diagnosisMs = 0
            return unknown("Waiting for a fresh stable workload window")
        }
        if (duration < 1_000) { goodMs = 0; badMs = 0; badIndications = emptySet(); diagnosisMs = 0; return unknown("Window too short") }
        val offered = counts.offered - old.offered
        val submitted = counts.submitted - old.submitted
        val encoded = counts.encoded - old.encoded
        val presented = counts.presented - old.presented
        // A mostly static scene legitimately produces far fewer frames. It cannot
        // certify capacity, and must not be treated as codec overload either.
        val expected = targetFps.toDouble() * duration / 1000.0
        if (offered < expected * 0.75 || offered == 0L || submitted > offered) {
            goodMs = 0; badMs = 0; badIndications = emptySet(); diagnosisMs = 0
            return unknown("Insufficient representative frame demand")
        }
        val indications = buildSet {
            if (submitted < offered * .75) add(Indication.HANDOFF_DEFICIT)
            if (presented < submitted * .70) add(Indication.PRESENTATION_DEFICIT)
            if (encoded < presented * .70) add(Indication.ENCODER_OUTPUT_DEFICIT)
        }
        val bad = indications.isNotEmpty()
        if (bad) {
            // A changing deficit is not six seconds of evidence for one stage.
            badMs += duration
            diagnosisMs = if (indications == badIndications) diagnosisMs + duration else duration
            badIndications = indications
            goodMs = 0
        } else { goodMs += duration; badMs = 0; badIndications = emptySet(); diagnosisMs = 0 }
        val state = when {
            badMs >= 6_000 -> State.PRESSURED
            bad -> State.OBSERVING
            goodMs >= 30_000 && directToCodec -> State.OBSERVED_SUSTAINED
            goodMs >= 30_000 -> State.LOCAL_PROGRESS
            else -> State.OBSERVING
        }
        val limitation = if (directToCodec) "codec-window swaps and output are not receiver proof"
            else "intermediate swaps and repeated codec frames cannot prove matched frames or sustained capacity"
        val qualified = if (state == State.PRESSURED && diagnosisMs >= 6_000) indications else emptySet()
        return Assessment(state, "Local encoder workload $state: offered=$offered submitted=$submitted presented=$presented encoded=$encoded over ${duration}ms at ${targetFps}fps; $limitation; game FPS unmeasured", qualified)
    }
    private fun reset(reason: String): Assessment {
        previous = null; at = null; fps = 0; directPresentation = null; goodMs = 0; badMs = 0; badIndications = emptySet(); diagnosisMs = 0
        return unknown(reason)
    }
    private fun unknown(reason: String) = Assessment(State.UNKNOWN, "Local encoder workload UNKNOWN: $reason; not a sustainability certification")
}
