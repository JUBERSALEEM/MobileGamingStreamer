package com.jubersaleem.mobilegamingstreamer.capture
class GameStreamAudioEffect(rate: () -> Int, stereo: () -> Boolean)
class ProcessedMixAudioSource : com.pedro.encoder.input.sources.audio.AudioSource() {
    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean) = true
    override fun start(getMicrophoneData: com.pedro.encoder.input.audio.GetMicrophoneData) {}
    override fun stop() {}
    override fun isRunning() = false
    override fun release() {}
    internal fun sampleCaptureProgress(now: Long) = AudioCaptureProgress.State.UNKNOWN
}
