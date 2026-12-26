package com.jubersaleem.mobilegamingstreamer.capture

import android.media.projection.MediaProjection
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.MediaProjectionHandler
import java.util.concurrent.locks.ReentrantLock

internal class PlaybackCaptureBusyException : IllegalStateException("Playback capture input is still changing")

/** Preserves RootEncoder's game-only source and effect. Counts its actual PCM
 * callback sizes after capture (also while muted), before the async encoder.
 * No extra recorder, copy, thread, or retained PCM. */
internal class ObservedGameAudioSource(private val projection: MediaProjection) : AudioSource() {
    // RootEncoder's InternalAudioSource uses a process-global projection on
    // stop. A newer source may have replaced that global before this one is
    // stopped, so retain the exact callback/projection pair we registered.
    private val projectionCallback = object : MediaProjection.Callback() {}
    private val source = createDelegate(projection, projectionCallback)
    private val progress = AudioCaptureProgress(false)
    // Serializes delegate lifecycle without holding the PCM callback lock while
    // RootEncoder's stop joins its producer thread.
    private val lifecycleLock = Any()
    private val callbackLock = Any()
    // Accessed only under lifecycleLock. Failed stops remain retryable.
    private var delegateStopped = false
    private var generation = 0L
    @Volatile private var active = false
    /** Explicit ADB-dumps-only diagnostics for the game-only capture leg. */
    @Volatile var playbackCaptureState: PlaybackCaptureState = PlaybackCaptureState.NOT_PREPARED
        private set
    @Volatile var createErrorClass: String? = null
        private set
    @Volatile var startErrorClass: String? = null
        private set
    @Volatile var gamePcmBytes: Long = 0L
        private set
    init { source.setAudioEffect(GameStreamAudioEffect({ source.sampleRate }, { source.isStereo })) }
    override fun create(sampleRate: Int, isStereo: Boolean, echoCanceler: Boolean, noiseSuppressor: Boolean): Boolean = synchronized(lifecycleLock) {
        delegateStopped = false
        progress.reset()
        gamePcmBytes = 0L
        createErrorClass = null
        startErrorClass = null
        playbackCaptureState = PlaybackCaptureState.NOT_PREPARED
        val created = try {
            source.init(sampleRate, isStereo, echoCanceler, noiseSuppressor)
        } catch (error: Throwable) {
            createErrorClass = error.javaClass.simpleName
            playbackCaptureState = PlaybackCaptureState.CREATE_FAILED
            throw error
        }
        playbackCaptureState = if (created) PlaybackCaptureState.PREPARED else PlaybackCaptureState.CREATE_FAILED
        created
    }
    override fun start(getMicrophoneData: GetMicrophoneData) { synchronized(lifecycleLock) {
        val token = synchronized(callbackLock) {
            if (active) return
            generation += 1
            progress.reset()
            active = true
            generation
        }
        delegateStopped = false
        try {
            withProjection(projection) { source.start(object : GetMicrophoneData {
                override fun inputPCMData(frame: Frame) {
                    synchronized(callbackLock) {
                        if (!active || generation != token) return
                        val stride = if (isStereo) 4 else 2
                        if (frame.offset >= 0 && frame.size > 0 && frame.size % stride == 0 &&
                            frame.offset <= frame.buffer.size && frame.size <= frame.buffer.size - frame.offset) {
                            progress.microphone(frame.size) // primary PCM input; no microphone is opened
                            gamePcmBytes += frame.size
                        }
                        getMicrophoneData.inputPCMData(frame)
                    }
                }
            }) }
            playbackCaptureState = PlaybackCaptureState.RUNNING
        } catch (error: Throwable) {
            startErrorClass = error.javaClass.simpleName
            playbackCaptureState = PlaybackCaptureState.START_FAILED
            synchronized(callbackLock) { if (generation == token) { active = false; generation += 1 } }
            // InternalAudioSource registers projection callback/thread before it
            // creates playback capture. If start fails, attempt its own cleanup;
            // preserve both exceptions if a vendor stop itself fails.
            try { stopDelegate() } catch (cleanup: Throwable) {
                if (cleanup !== error) error.addSuppressed(cleanup)
            }
            throw error
        }
    } }
    private fun stopDelegate() {
        var failure: Throwable? = null
        try { withProjection(projection) { source.stop() } } catch (error: Throwable) { failure = error }
        // Always unregister on the projection that owned this source, even if
        // upstream stopped against a newer global or its recorder stop threw.
        try { projection.unregisterCallback(projectionCallback) } catch (error: Throwable) {
            val first = failure
            if (first == null) failure = error else if (first !== error) first.addSuppressed(error)
        }
        if (failure != null) throw failure
        delegateStopped = true
    }
    override fun stop() = synchronized(lifecycleLock) {
        synchronized(callbackLock) { active = false; generation += 1 }
        if (!delegateStopped) stopDelegate()
        if (playbackCaptureState != PlaybackCaptureState.START_FAILED)
            playbackCaptureState = PlaybackCaptureState.STOPPED
    }
    override fun isRunning(): Boolean = active && source.isRunning()
    override fun release() = synchronized(lifecycleLock) {
        synchronized(callbackLock) { active = false; generation += 1 }
        playbackCaptureState = PlaybackCaptureState.NOT_PREPARED
        // RootEncoder's release() is empty, while init() has already prepared
        // an AudioRecord. Release-before-start must stop that delegate too.
        var failure: Throwable? = null
        if (!delegateStopped) try { stopDelegate() } catch (error: Throwable) { failure = error }
        try { source.release() } catch (error: Throwable) {
            val first = failure
            if (first == null) failure = error else if (first !== error) first.addSuppressed(error)
        }
        if (failure != null) throw failure
    }
    fun mute() = source.mute()
    fun unMute() = source.unMute()
    fun sampleCaptureProgress(now: Long) = progress.sample(now, sampleRate, if (isStereo) 2 else 1, isRunning())

    companion object {
        // All MGS InternalAudioSource use goes through this wrapper. Upstream
        // changes a process-global projection in its constructor and reads it
        // again in start/stop. Serialize those operations and restore the exact
        // source's projection before each one, not just before construction.
        private val projectionLock = ReentrantLock()
        private fun createDelegate(projection: MediaProjection, callback: MediaProjection.Callback): InternalAudioSource {
            // Construction happens on the service thread; do not block it on
            // another source's potentially slow AudioRecord lifecycle call.
            if (projectionLock.isHeldByCurrentThread || !projectionLock.tryLock()) throw PlaybackCaptureBusyException()
            try {
                MediaProjectionHandler.mediaProjection = projection
                return InternalAudioSource(projection, callback)
            } finally {
                if (MediaProjectionHandler.mediaProjection === projection) MediaProjectionHandler.mediaProjection = null
                projectionLock.unlock()
            }
        }
        private inline fun <T> withProjection(projection: MediaProjection, operation: () -> T): T {
            check(!projectionLock.isHeldByCurrentThread) { "Reentrant playback capture lifecycle" }
            projectionLock.lock()
            try {
                MediaProjectionHandler.mediaProjection = projection
                return operation()
            } finally {
                // The playback configuration keeps its own projection; do not
                // retain a stopped session in the library singleton afterwards.
                if (MediaProjectionHandler.mediaProjection === projection) MediaProjectionHandler.mediaProjection = null
                projectionLock.unlock()
            }
        }
    }
}

internal fun audioInputProgress(source: AudioSource?, now: Long): AudioCaptureProgress.State? = when (source) {
    is ProcessedMixAudioSource -> source.sampleCaptureProgress(now)
    is ObservedGameAudioSource -> source.sampleCaptureProgress(now)
    else -> null
}
