package com.jubersaleem.mobilegamingstreamer.capture

/** Counts input PCM, not signal quality or receiver playback. A missing or stalled
 * leg cannot be disguised by the mixer's intentional silence substitution. */
internal class AudioCaptureProgress(private val gameRequired: Boolean) {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, STALLED }
    private var micBytes = 0L
    private var gameBytes = 0L
    private var lastAt: Long? = null
    private var previousMic = 0L
    private var previousGame = 0L
    private var clearSince: Long? = null
    @Synchronized fun microphone(bytes: Int) { if (bytes > 0) micBytes += bytes }
    @Synchronized fun game(bytes: Int) { if (bytes > 0) gameBytes += bytes }
    @Synchronized fun reset() {
        micBytes = 0; gameBytes = 0; lastAt = null; previousMic = 0; previousGame = 0; clearSince = null
    }
    @Synchronized fun sample(now: Long, rate: Int, channels: Int, running: Boolean): State {
        if (now < 0 || rate !in 8000..192000 || channels !in 1..2 || !running) {
            lastAt = null; clearSince = null; return State.UNKNOWN
        }
        val previous = lastAt
        if (previous != null && now <= previous) { clearSince = null; return State.UNKNOWN }
        val duration = if (previous == null) 0 else now - previous
        val mic = micBytes - previousMic
        val game = gameBytes - previousGame
        previousMic = micBytes; previousGame = gameBytes; lastAt = now
        if (previous == null || duration !in 500..5000 || mic < 0 || game < 0) {
            clearSince = null; return State.UNKNOWN
        }
        if (mic == 0L || gameRequired && game == 0L) { clearSince = null; return State.STALLED }
        val expected = rate.toDouble() * channels * 2 * duration / 1000.0
        if (mic < expected * .7 || mic > expected * 1.5 ||
            gameRequired && (game < expected * .7 || game > expected * 1.5)) {
            clearSince = null; return State.UNKNOWN
        }
        if (clearSince == null) clearSince = previous
        return if (now - checkNotNull(clearSince) >= 6000) State.LOCAL_PROGRESS else State.OBSERVING
    }
}

/** Both must advance in the same observation window; not A/V sync certification. */
internal fun combinedLocalAudio(capture: AudioCaptureProgress.State?, encoded: AudioEncodedProgress.State): AudioEncodedProgress.State = when {
    capture == AudioCaptureProgress.State.STALLED || encoded == AudioEncodedProgress.State.STALLED -> AudioEncodedProgress.State.STALLED
    capture == AudioCaptureProgress.State.LOCAL_PROGRESS && encoded == AudioEncodedProgress.State.LOCAL_PROGRESS -> AudioEncodedProgress.State.LOCAL_PROGRESS
    capture == null || capture == AudioCaptureProgress.State.UNKNOWN || encoded == AudioEncodedProgress.State.UNKNOWN -> AudioEncodedProgress.State.UNKNOWN
    else -> AudioEncodedProgress.State.OBSERVING
}
