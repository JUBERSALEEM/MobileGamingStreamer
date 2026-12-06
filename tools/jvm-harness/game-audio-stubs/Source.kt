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
class InternalAudioSource(projection: android.media.projection.MediaProjection,
    private val projectionCallback: android.media.projection.MediaProjection.Callback? = null) : AudioSource() {
    companion object {
        lateinit var latest: InternalAudioSource
        var globalProjection: android.media.projection.MediaProjection
            get() = checkNotNull(com.pedro.encoder.input.sources.MediaProjectionHandler.mediaProjection)
            set(value) { com.pedro.encoder.input.sources.MediaProjectionHandler.mediaProjection = value }
    }
    init { latest = this; globalProjection = projection }
    var callback: GetMicrophoneData? = null; var running = false; var muted = false; var effectSet = false
    var failStart = false; var stopCount = 0; var failedStops = 0
    var entered: java.util.concurrent.CountDownLatch? = null; var resume: java.util.concurrent.CountDownLatch? = null
    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean) = true
    override fun start(getMicrophoneData: GetMicrophoneData) {
        callback = getMicrophoneData; running = true
        projectionCallback?.let { globalProjection.callbacks.add(it) }
        entered?.countDown(); resume?.await()
        if (failStart) throw IllegalStateException("start failure")
    }
    override fun stop() {
        stopCount++
        if (failedStops > 0) { failedStops--; throw IllegalStateException("stop failure") }
        running = false; callback = null
        projectionCallback?.let { globalProjection.unregisterCallback(it) }
    }
    override fun isRunning() = running
    override fun release() {}
    fun mute() { muted = true }; fun unMute() { muted = false }
    fun setAudioEffect(effect: com.jubersaleem.mobilegamingstreamer.capture.GameStreamAudioEffect) { effectSet = true }
    fun emit(frame: Frame) { callback?.inputPCMData(frame) }
}
