package com.jubersaleem.mobilegamingstreamer.capture

/**
 * The part of the shared audio path that failed to start (Directive Priority 1).
 *
 * The shared source mixes two legs: the microphone and the game playback
 * capture. Before this type existed, a failed start reported one generic
 * message, so the user could not tell which leg to fix.
 */
enum class AudioLeg { MICROPHONE, GAME_AUDIO, ENCODER }

/** Pure wording for an audio start refusal. Android-free and JVM-testable. */
object AudioStartFailure {

    /** The message used when the failing leg is not known (unchanged from before). */
    const val UNKNOWN_LEG_MESSAGE =
        "microphone or game audio did not start. Check that microphone access is allowed " +
        "for this app and that no other app is recording audio, then start again"

    fun refusalText(leg: AudioLeg?): String = when (leg) {
        AudioLeg.MICROPHONE ->
            "the microphone did not start. Check that microphone access is allowed for this " +
                "app and that no other app is recording audio, then start again"
        AudioLeg.GAME_AUDIO ->
            "game audio capture did not start. In the Android consent dialog enable audio " +
                "sharing (or choose Share Entire Screen), allow the game's audio capture policy, " +
                "and check that no other app is capturing audio, then start again"
        AudioLeg.ENCODER ->
            "the audio encoder did not start. Start the broadcast again"
        null -> UNKNOWN_LEG_MESSAGE
    }
}
