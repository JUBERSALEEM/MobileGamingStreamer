package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * How the card's three switches map to real state. Each switch shows what the
 * leg is actually doing, read back from the service, not what was last tapped.
 *
 * - Local speaker: on = device music stream not muted.
 * - Stream audio: on = stream audio not muted.
 * - Microphone: on = mic not muted (game audio keeps flowing either way).
 *
 * Pure Kotlin, so the mapping is unit-tested.
 */
object FloatingToggles {
    fun onOffLabel(on: Boolean): String = if (on) "ON" else "OFF"

    fun speakerSwitchOn(speakerMuted: Boolean): Boolean = !speakerMuted

    fun streamAudioSwitchOn(streamAudioMuted: Boolean): Boolean = !streamAudioMuted

    fun microphoneSwitchOn(micMuted: Boolean): Boolean = !micMuted
}
