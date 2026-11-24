package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * The single-encoder truth, applied honestly to multi-destination GO LIVE.
 *
 * The engine (`capture/MultiRtmpStream.kt`) owns ONE video encoder and
 * fans the SAME encoded packets to every RTMP client: `getVideoDataImp`
 * forwards one `ByteBuffer` to the primary, secondary and every extra
 * client, and `onVideoInfoImp` sends them all the same SPS/PPS. RootEncoder
 * 2.8.1 `StreamBase` has a single `videoEncoder` + `glInterface`.
 *
 * Therefore two destinations CAN both receive video, but they cannot
 * receive DIFFERENT video. Asking for YouTube 1440p landscape AND custom
 * RTMP 1080p portrait is not "two profiles": it is two incompatible
 * outputs from one encoder.
 *
 * This object refuses that combination up front, with a message naming
 * exactly which two destinations disagree and about what. The alternative
 * designs were both rejected:
 *
 * - silently sending every destination the first destination's profile
 *   (the portrait RTMP would quietly receive landscape 1440p — the user's
 *   explicit requirement forbids exactly this);
 * - rotating/cropping one of them post-encode (impossible: the packets are
 *   already encoded at a fixed resolution).
 *
 * Pure Kotlin with no Android dependencies.
 */
object MultiOutputCompatibility {
    /** Result of checking one selection. */
    sealed interface Result {
        /** Every enabled destination can share this encoder output. */
        data class Compatible(val shared: DestinationProfile) : Result

        /**
         * No destination is enabled — not an error, but nothing to do.
         */
        data object NoDestinations : Result

        /**
         * Two destinations demand different encoder output.
         *
         * @param aLabel first destination's display name
         * @param bLabel second destination's display name
         * @param difference human description of the first mismatch
         */
        data class Incompatible(
            val aLabel: String,
            val bLabel: String,
            val difference: String
        ) : Result {
            /**
             * User-facing line; names both destinations and the field.
             *
             * Wording contract (Stage 0): this sentence describes what
             * the currently RUNNING build can do, and is asserted by
             * test to contain no capability disclaimer. When independent
             * per-destination encoding ships, the *last* sentence is
             * replaced with the new remedy — the diagnosis above it
             * ("need different X") stays correct forever, because that
             * is a statement about the two profiles, not the engine.
             */
            fun message(): String =
                "\"$aLabel\" and \"$bLabel\" need different $difference, so they " +
                    "cannot share one encoder in the same session. Change one of them " +
                    "so both match, or stream to them one after the other."
        }
    }

    /**
     * Check a selection.
     *
     * @param outputs destination label → its profile, in the order the
     *   session will publish (the first entry is the one whose profile
     *   the shared encoder would actually use).
     */
    fun check(outputs: List<Pair<String, DestinationProfile>>): Result {
        if (outputs.isEmpty()) return Result.NoDestinations
        val first = outputs.first()
        for (other in outputs.drop(1)) {
            if (!DestinationProfileRules.sameOutput(first.second, other.second)) {
                return Result.Incompatible(
                    aLabel = first.first,
                    bLabel = other.first,
                    difference = DestinationProfileRules.describeDifference(
                        first.second, other.second
                    ) ?: "output settings"
                )
            }
        }
        return Result.Compatible(first.second)
    }

    /**
     * Compact dashboard line for the active selection, e.g.
     * "YouTube 1440p60 landscape + Manual RTMP 1080p60 landscape".
     * Honest about sharing when outputs match.
     */
    fun describe(outputs: List<Pair<String, DestinationProfile>>): String {
        if (outputs.isEmpty()) return "No destination enabled"
        if (outputs.size == 1) {
            val (label, profile) = outputs.first()
            return "$label ${profile.label()}"
        }
        return when (val result = check(outputs)) {
            is Result.Incompatible -> result.message()
            else -> outputs.joinToString(" + ") { (label, profile) ->
                "$label ${profile.label()}"
            } + " (shared encoder)"
        }
    }
}
