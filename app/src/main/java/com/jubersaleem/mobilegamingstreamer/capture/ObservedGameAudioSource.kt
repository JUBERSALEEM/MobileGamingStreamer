package com.jubersaleem.mobilegamingstreamer.capture

import android.media.projection.MediaProjection
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource

/** Preserves RootEncoder's game-only source and effect. Counts its actual PCM
 * callback sizes after capture (also while muted), before the async encoder.
 * No extra recorder, copy, thread, or retained PCM. */
internal class ObservedGameAudioSource(projection: MediaProjection) : AudioSource() {
    private val source = InternalAudioSource(projection)
    private val progress = AudioCaptureProgress(false)
    private val callbackLock = Any()
    private var generation = 0L
    @Volatile private var active = false
    init { source.setAudioEffect(GameStreamAudioEffect({ source.sampleRate }, { source.isStereo })) }
    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean): Boolean {
        progress.reset()
        return source.init(sampleRate, isStereo, echoCanceler, noiseSuppressor)
    }
    override fun start(getMicrophoneData: GetMicrophoneData) {
        val token = synchronized(callbackLock) {
            if (active) return
            generation += 1
            progress.reset()
            active = true
            generation
        }
        try {
            source.start(object : GetMicrophoneData {
                override fun inputPCMData(frame: Frame) {
                    synchronized(callbackLock) {
                        if (!active || generation != token) return
                        val stride = if (isStereo) 4 else 2
                        if (frame.offset >= 0 && frame.size > 0 && frame.size % stride == 0 &&
                            frame.offset <= frame.buffer.size && frame.size <= frame.buffer.size - frame.offset)
                            progress.microphone(frame.size) // primary PCM input; no microphone is opened
                        getMicrophoneData.inputPCMData(frame)
                    }
                }
            })
        } catch (error: Throwable) {
            synchronized(callbackLock) { if (generation == token) active = false }
            throw error
        }
    }
    override fun stop() {
        synchronized(callbackLock) { active = false; generation += 1 }
        source.stop()
    }
    override fun isRunning(): Boolean = active && source.isRunning()
    override fun release() {
        synchronized(callbackLock) { active = false; generation += 1 }
        source.release()
    }
    fun mute() = source.mute()
    fun unMute() = source.unMute()
    fun sampleCaptureProgress(now: Long) = progress.sample(now, sampleRate, if (isStereo) 2 else 1, isRunning())
}

internal fun audioInputProgress(source: AudioSource?, now: Long): AudioCaptureProgress.State? = when (source) {
    is ProcessedMixAudioSource -> source.sampleCaptureProgress(now)
    is ObservedGameAudioSource -> source.sampleCaptureProgress(now)
    else -> null
}
