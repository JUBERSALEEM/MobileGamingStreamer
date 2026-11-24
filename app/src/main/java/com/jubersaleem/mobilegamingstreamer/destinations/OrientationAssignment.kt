package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * Phase 4: assigning orientations to platforms.
 *
 * The requirement is two independent orientation patterns, where **either
 * platform may take either orientation** — YouTube is not assumed
 * landscape and RTMP is not assumed portrait. So this models two LANES
 * (a landscape lane and a portrait lane) and lets the user place
 * platforms into them freely.
 *
 * ## Why a lane model rather than two hard-coded dropdowns
 *
 * Two separate dropdowns that each carry their own quality/fps invites a
 * contradictory state: landscape says 1440p60, portrait says 1440p60, and
 * nothing says which platform is in which. A lane model makes the
 * platform → orientation assignment explicit and makes the impossible
 * combinations expressible-but-refused instead of silently wrong.
 *
 * ## What is refused and why
 *
 * The engine opens at most one encoder per orientation, and two different
 * encodings cannot share one orientation (one encoder, one resolution).
 * Therefore:
 *
 * - two platforms in the SAME lane is fine — they share that encode
 *   (the proven fan-out path);
 * - the lanes must not request the same output settings if both are in
 *   use, because that is one encoder's worth of work described twice;
 * - a platform may appear in only one lane.
 *
 * Pure Kotlin, no Android types.
 */
object OrientationAssignment {

    /** The two lanes a platform can be assigned to. */
    enum class Lane(val orientation: OutputOrientation, val displayName: String) {
        LANDSCAPE(OutputOrientation.LANDSCAPE, "Landscape"),
        PORTRAIT(OutputOrientation.PORTRAIT, "Portrait")
    }

    /** One platform placed in a lane with its own output settings. */
    data class Assignment(
        val destinationId: String,
        val label: String,
        val lane: Lane,
        val quality: String,
        val fps: Int,
        val scaling: ScalingMode = if (lane == Lane.PORTRAIT) ScalingMode.FILL else ScalingMode.FIT
    ) {
        fun toProfile(): DestinationProfile = DestinationProfile(
            orientation = lane.orientation,
            quality = quality,
            fps = fps,
            scaling = scaling
        )

        /** Never contains a URL or key: this type holds neither. */
        fun describe(): String = "$label ${lane.displayName} $quality@$fps"
    }

    /** Why an assignment set cannot start. */
    sealed class Conflict {
        /** User-facing explanation. Declared here so callers holding a
         * `Conflict` can describe it without a type test. */
        abstract fun describe(): String

        /** The same platform was placed in both lanes. */
        data class DuplicatePlatform(val label: String) : Conflict() {
            override fun describe(): String =
                "$label is in both the landscape and portrait groups. " +
                    "A platform can only stream one orientation at a time."
        }

        /** Both lanes in use, asking for the same encode. */
        data class SameOutputTwice(val detail: String) : Conflict() {
            override fun describe(): String =
                "Both groups are asking for the same output ($detail). " +
                    "Put those platforms in one group, or give the groups " +
                    "different quality or frame rate."
        }

        /** No platform placed at all. */
        object Empty : Conflict() {
            override fun describe(): String =
                "Choose at least one platform and its orientation."
        }
    }

    /** The result of evaluating an assignment set. */
    data class Plan(
        val assignments: List<Assignment>,
        val conflict: Conflict? = null
    ) {
        val isStartable: Boolean get() = conflict == null && assignments.isNotEmpty()

        /** Assignments in the landscape lane. */
        fun landscape(): List<Assignment> = assignments.filter { it.lane == Lane.LANDSCAPE }

        /** Assignments in the portrait lane. */
        fun portrait(): List<Assignment> = assignments.filter { it.lane == Lane.PORTRAIT }

        /**
         * True only when both lanes are genuinely in use with different
         * outputs — the only case that needs independent encoders.
         */
        val usesBothOrientations: Boolean
            get() = isStartable && landscape().isNotEmpty() && portrait().isNotEmpty()

        /** Short, URL-free summary for the UI and logs. */
        fun describe(): String {
            conflict?.let { return it.describe() }
            if (assignments.isEmpty()) return "No platforms chosen"
            return assignments.joinToString(" + ") { it.describe() }
        }
    }

    /**
     * Evaluate an assignment set.
     *
     * Order matters for the message the user sees: a duplicate platform is
     * reported before an output clash, because "you put YouTube in both
     * groups" is the more actionable fact.
     */
    fun evaluate(assignments: List<Assignment>): Plan {
        if (assignments.isEmpty()) return Plan(emptyList(), Conflict.Empty)

        val duplicated = assignments
            .groupBy { it.destinationId }
            .entries
            .firstOrNull { entry -> entry.value.map { it.lane }.distinct().size > 1 }
        if (duplicated != null) {
            val label = duplicated.value.first().label
            return Plan(assignments, Conflict.DuplicatePlatform(label))
        }

        val landscape = assignments.filter { it.lane == Lane.LANDSCAPE }
        val portrait = assignments.filter { it.lane == Lane.PORTRAIT }

        // Each lane is encoded exactly once, so everything inside a lane
        // must agree with its lane-mates. This holds whether or not the
        // other lane is in use: two platforms sharing one encoder cannot
        // receive two different resolutions.
        val sameWithin = landscape.distinctBy { it.quality to it.fps }.size > 1 ||
            portrait.distinctBy { it.quality to it.fps }.size > 1
        if (sameWithin) {
            return Plan(
                assignments,
                Conflict.SameOutputTwice("platforms in one group disagree")
            )
        }

        if (landscape.isNotEmpty() && portrait.isNotEmpty()) {
            // And the two lanes must not be the same work described twice.
            val l = landscape.first()
            val p = portrait.first()
            if (l.quality == p.quality && l.fps == p.fps) {
                return Plan(
                    assignments,
                    Conflict.SameOutputTwice("${l.quality}@${l.fps}")
                )
            }
        }
        return Plan(assignments)
    }

    /**
     * The default placement: everything landscape, which is what a fresh
     * install has always produced and keeps the single-lane stream
     * reachable without any orientation decisions.
     */
    fun defaultAssignment(
        destinationIds: List<Pair<String, String>>,
        quality: String,
        fps: Int
    ): List<Assignment> = destinationIds.map { (id, label) ->
        Assignment(
            destinationId = id,
            label = label,
            lane = Lane.LANDSCAPE,
            quality = quality,
            fps = fps
        )
    }

    /** Move one platform to a lane, leaving the rest untouched. */
    fun moveTo(assignments: List<Assignment>, destinationId: String, lane: Lane): List<Assignment> =
        assignments.map { assignment ->
            if (assignment.destinationId == destinationId) {
                assignment.copy(
                    lane = lane,
                    // Keep the scaling appropriate to the new lane unless
                    // the user has explicitly chosen one.
                    scaling = if (lane == Lane.PORTRAIT) ScalingMode.FILL else ScalingMode.FIT
                )
            } else {
                assignment
            }
        }

    /**
     * The profiles this assignment set produces, keyed by destination id.
     *
     * This is the seam that makes the lanes drive the REAL pipeline: the
     * returned map is exactly the shape `destinationProfiles` and
     * `LiveOutputPlan` already consume, so the same values that are shown
     * on the stream page are the ones encoded. A refused set produces an
     * empty map, so a refused combination cannot reach the encoder.
     */
    fun toProfiles(assignments: List<Assignment>): Map<String, DestinationProfile> {
        if (!evaluate(assignments).isStartable) return emptyMap()
        return assignments.associate { it.destinationId to it.toProfile() }
    }

    /**
     * The routed shape the service consumes: one entry per destination with
     * its profile and whether it needs its own encoder.
     *
     * Membership of a lane is what decides independence — not the platform
     * id. A single lane means one shared encode even with several
     * platforms in it.
     */
    fun toRequested(
        assignments: List<Assignment>,
        endpointsConfigured: Set<String>
    ): List<com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting.Requested> =
        assignments.map { assignment ->
            com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting.Requested(
                destinationId = assignment.destinationId,
                label = assignment.label,
                profile = assignment.toProfile(),
                endpointConfigured = assignment.destinationId in endpointsConfigured
            )
        }

    /** Update the output settings of one lane. */
    fun setLaneOutput(
        assignments: List<Assignment>,
        lane: Lane,
        quality: String,
        fps: Int
    ): List<Assignment> = assignments.map { assignment ->
        if (assignment.lane == lane) assignment.copy(quality = quality, fps = fps)
        else assignment
    }
}
