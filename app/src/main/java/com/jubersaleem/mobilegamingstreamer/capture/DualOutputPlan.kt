package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation

/**
 * Phase 2: decide, before anything starts, HOW this session will encode.
 *
 * The engine now has two very different modes and choosing the wrong one
 * silently would be the exact dishonesty this project forbids:
 *
 * - [EngineMode.SHARED_ENCODER] — every destination wants the same
 *   output. One encoder, fanned out to N sockets. This is the path that
 *   already works and is proven; it must not regress.
 * - [EngineMode.DUAL_PIPELINE] — destinations want different outputs.
 *   Each gets its own encoder, transform and transport.
 *
 * The decision is made from the destinations' real profiles, never from
 * a UI toggle, so the UI cannot claim a capability the engine will not
 * actually deliver.
 *
 * Pure Kotlin: no Android types, exhaustively unit testable.
 */
object DualOutputPlan {

    enum class EngineMode {
        /** One encode, N sends. */
        SHARED_ENCODER,

        /** One encode per destination, each with its own transform/transport. */
        DUAL_PIPELINE
    }

    /** One destination's assigned output for this session. */
    data class Assignment(
        /** Destination id (`youtube`, or a custom destination id). */
        val destinationId: String,
        val label: String,
        val profile: DestinationProfile
    ) {
        fun dimensions(): Pair<Int, Int> = profile.dimensions()
        fun orientationWord(): String =
            if (profile.orientation == OutputOrientation.PORTRAIT) "PORTRAIT" else "LANDSCAPE"
    }

    /** A decided session. Either a shared encoder or independent pipelines. */
    data class Decision(
        val mode: EngineMode,
        val assignments: List<Assignment>,
        /**
         * For [EngineMode.SHARED_ENCODER], the single profile the encoder
         * is prepared with. Null in dual mode (each pipeline has its own).
         */
        val sharedProfile: DestinationProfile?
    ) {
        val isDual: Boolean get() = mode == EngineMode.DUAL_PIPELINE

        /** Honest one-liner for status/dashboard. */
        fun describe(): String = when (mode) {
            EngineMode.SHARED_ENCODER -> {
                val profile = sharedProfile
                if (profile == null) "No output configured"
                else assignments.joinToString(" + ") { it.label } +
                    " — shared encoder, ${profile.label()}"
            }
            EngineMode.DUAL_PIPELINE -> assignments.joinToString(" + ") { assignment ->
                val (w, h) = assignment.dimensions()
                "${assignment.label} ${assignment.orientationWord().lowercase()} ${w}x$h"
            } + " — independent encoders"
        }
    }

    /**
     * True only when two profiles would render AND encode identically.
     *
     * Deliberately stricter than [DestinationProfileRules.sameOutput],
     * which compares encoded size/fps/bitrate but not framing. One
     * encoder produces one picture, so two destinations that differ in
     * [DestinationProfile.scaling] or crop position cannot share it —
     * calling them "shared" would silently discard one destination's
     * framing, which is exactly the dishonesty this phase forbids.
     */
    fun sameRendering(a: DestinationProfile, b: DestinationProfile): Boolean =
        DestinationProfileRules.sameOutput(a, b) &&
            a.scaling == b.scaling &&
            a.cropPanPercent == b.cropPanPercent &&
            a.cropTiltPercent == b.cropTiltPercent

    /** Why a requested configuration cannot be honoured, or null. */
    sealed interface Blocker {
        /** A profile would be rejected by the encoder gate. */
        data class InvalidProfile(val label: String, val message: String) : Blocker {
            fun describe(): String = "$label: $message"
        }

        /** Nothing selected. */
        data object NoDestinations : Blocker {
            fun describe(): String = "Select at least one destination."
        }

        /**
         * More destinations than the engine can give independent pipelines
         * to. Reported explicitly rather than silently pairing two of them
         * onto one encoder.
         */
        data class TooManyIndependentOutputs(val count: Int, val max: Int) : Blocker {
            fun describe(): String =
                "This device can drive $max independent encoder(s), but $count destinations " +
                    "need different output settings. Give them the same settings, or stream " +
                    "those destinations one after the other."
        }

        /** Two destinations want the same encoder slot but different video. */
        data class DuplicateOrientation(
            val aLabel: String,
            val bLabel: String,
            val orientation: String
        ) : Blocker {
            fun describe(): String =
                "\"$aLabel\" and \"$bLabel\" are both assigned to the $orientation layout " +
                    "but need different settings. A layout drives one encoder, so they must match, " +
                    "or move one to the other layout."
        }
    }

    /**
     * Independent encoders this build will ever open at once.
     *
     * Two: one landscape layout, one portrait layout. This is a *design*
     * limit (two named layouts), not a claim about what hardware can
     * sustain — that remains a device-verification question.
     */
    const val MAX_INDEPENDENT_PIPELINES = 2

    /**
     * Decide the engine mode for a set of assignments.
     *
     * @return the decision, or a [Blocker] explaining exactly why not.
     */
    fun decide(assignments: List<Assignment>): Result<Decision> {
        if (assignments.isEmpty()) {
            return Result.failure(IllegalArgumentException(Blocker.NoDestinations.describe()))
        }
        for (assignment in assignments) {
            val problem = DestinationProfileRules.validate(assignment.profile)
            if (problem != null) {
                return Result.failure(
                    IllegalArgumentException(
                        Blocker.InvalidProfile(assignment.label, problem).describe()
                    )
                )
            }
        }

        val reference = assignments.first().profile
        val allIdentical = assignments.all {
            sameRendering(reference, it.profile)
        }
        if (allIdentical) {
            return Result.success(
                Decision(
                    mode = EngineMode.SHARED_ENCODER,
                    assignments = assignments,
                    sharedProfile = reference
                )
            )
        }

        // Differing outputs: every distinct output needs its own encoder.
        val distinct = mutableListOf<DestinationProfile>()
        for (assignment in assignments) {
            if (distinct.none { sameRendering(it, assignment.profile) }) {
                distinct.add(assignment.profile)
            }
        }
        if (distinct.size > MAX_INDEPENDENT_PIPELINES) {
            return Result.failure(
                IllegalArgumentException(
                    Blocker.TooManyIndependentOutputs(
                        distinct.size, MAX_INDEPENDENT_PIPELINES
                    ).describe()
                )
            )
        }

        // Two destinations may share a layout, but only if they want the
        // same thing. Two DIFFERENT outputs in the same orientation would
        // otherwise silently share one encoder.
        val byOrientation = assignments.groupBy { it.profile.orientation }
        for ((orientation, group) in byOrientation) {
            if (group.size < 2) continue
            val first = group.first()
            for (other in group.drop(1)) {
                if (!sameRendering(first.profile, other.profile)) {
                    return Result.failure(
                        IllegalArgumentException(
                            Blocker.DuplicateOrientation(
                                first.label, other.label, orientation.name
                            ).describe()
                        )
                    )
                }
            }
        }

        return Result.success(
            Decision(
                mode = EngineMode.DUAL_PIPELINE,
                assignments = assignments,
                sharedProfile = null
            )
        )
    }

    /**
     * Group assignments into the pipelines the engine will actually open.
     *
     * Destinations that want the same output share one pipeline (and one
     * encoder). Only valid for a [Decision] that already succeeded.
     */
    fun pipelinesOf(decision: Decision): List<Assignment> {
        if (!decision.isDual) return listOfNotNull(
            decision.assignments.firstOrNull()?.let {
                Assignment(it.destinationId, it.label, decision.sharedProfile ?: it.profile)
            }
        )
        val out = mutableListOf<Assignment>()
        for (assignment in decision.assignments) {
            if (out.none { sameRendering(it.profile, assignment.profile) }) {
                out.add(assignment)
            }
        }
        return out
    }

    /**
     * Which destinations share each pipeline (for honest reporting: a
     * pipeline can carry more than one socket).
     */
    fun destinationsPerPipeline(decision: Decision): List<List<String>> {
        val pipelines = pipelinesOf(decision)
        return pipelines.map { pipeline ->
            decision.assignments
                .filter { sameRendering(it.profile, pipeline.profile) }
                .map { it.destinationId }
        }
    }
}
