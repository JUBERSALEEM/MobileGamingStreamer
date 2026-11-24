package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * What the session will actually encode and publish, decided ONCE at
 * GO LIVE from the per-destination profiles.
 *
 * This is the seam between "each destination has its own settings" and
 * "the engine has one encoder": the plan carries the ONE profile the
 * encoder will use plus the outputs that will receive it, and it refuses
 * to be built when those outputs disagree.
 *
 * Pure Kotlin with no Android dependencies.
 */
data class LiveOutputPlan(
    /** Destination label → profile, in publish order. */
    val outputs: List<Pair<String, DestinationProfile>>,
    /** The profile the shared encoder will actually be prepared with. */
    val encoderProfile: DestinationProfile
) {
    /** Session orientation word for the encoder intent (`LANDSCAPE`/`PORTRAIT`). */
    fun orientationIntent(): String =
        if (encoderProfile.orientation == OutputOrientation.PORTRAIT) "PORTRAIT" else "LANDSCAPE"

    /** Resolution rung for the encoder intent. */
    fun qualityIntent(): String = encoderProfile.quality

    /** Frame rate for the encoder intent (already snapped). */
    fun fpsIntent(): Int = DestinationProfileRules.snapFps(encoderProfile.fps)

    /** Bitrate for the encoder intent, in kbps. */
    fun bitrateKbpsIntent(): Int = encoderProfile.effectiveVideoBitrateKbps()

    /** Destination labels in publish order. */
    fun labels(): List<String> = outputs.map { it.first }

    /** Dashboard line describing the plan (honest about sharing). */
    fun describe(): String = MultiOutputCompatibility.describe(outputs)

    companion object {
        /**
         * Build a plan, or explain why it is impossible.
         *
         * The single destination's profile genuinely drives the encoder
         * (including real portrait dimensions). With several
         * destinations, the shared encoder can only honour one output,
         * so differing profiles are refused with both names and the
         * differing field.
         */
        fun build(
            outputs: List<Pair<String, DestinationProfile>>
        ): Result<LiveOutputPlan> {
            // Reject an unusable profile before anything starts.
            for ((label, profile) in outputs) {
                val problem = DestinationProfileRules.validate(profile)
                if (problem != null) {
                    return Result.failure(
                        IllegalArgumentException("$label: $problem")
                    )
                }
            }
            return when (val check = MultiOutputCompatibility.check(outputs)) {
                is MultiOutputCompatibility.Result.Compatible ->
                    Result.success(
                        LiveOutputPlan(
                            outputs = outputs,
                            encoderProfile = check.shared
                        )
                    )
                is MultiOutputCompatibility.Result.NoDestinations ->
                    Result.failure(
                        IllegalArgumentException("Select at least one destination.")
                    )
                is MultiOutputCompatibility.Result.Incompatible ->
                    Result.failure(IllegalArgumentException(check.message()))
            }
        }
    }
}
