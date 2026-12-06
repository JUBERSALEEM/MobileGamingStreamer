package com.pedro.encoder.input.sources.audio
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.GetMicrophoneData
abstract class AudioSource {
    var sampleRate = 0; var isStereo = true; var created = false
    fun init(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean): Boolean {
        this.sampleRate = sampleRate; this.isStereo = isStereo
        created = create(sampleRate, isStereo, echoCanceler, noiseSuppressor); return created
    }
    protected abstract fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean): Boolean
    abstract fun start(getMicrophoneData: GetMicrophoneData)
    abstract fun stop()
    abstract fun isRunning(): Boolean
    abstract fun release()
}
class InternalAudioSource(projection: android.media.projection.MediaProjection) : AudioSource() {
    companion object { lateinit var latest: InternalAudioSource }
    init { latest = this }
    var callback: GetMicrophoneData? = null; var running = false; var muted = false; var effectSet = false
    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean) = true
    override fun start(getMicrophoneData: GetMicrophoneData) { callback = getMicrophoneData; running = true }
    override fun stop() { running = false; callback = null }
    override fun isRunning() = running
    override fun release() {}
    fun mute() { muted = true }; fun unMute() { muted = false }
    fun setAudioEffect(effect: com.jubersaleem.mobilegamingstreamer.capture.GameStreamAudioEffect) { effectSet = true }
    fun emit(frame: Frame) { callback?.inputPCMData(frame) }
}
