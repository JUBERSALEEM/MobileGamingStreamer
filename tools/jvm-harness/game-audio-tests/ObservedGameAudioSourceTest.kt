package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.InternalAudioSource

class ObservedGameAudioSourceTest {
    @Test fun retainsGameSourceMuteAndFrameOwnershipWhileDetectingStalls() {
        val source = ObservedGameAudioSource(android.media.projection.MediaProjection())
        val delegate = InternalAudioSource.latest
        assertTrue(delegate.effectSet)
        assertTrue(source.init(48000, true, false, false))
        var last: Frame? = null
        source.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { last = frame } })
        assertEquals(AudioCaptureProgress.State.UNKNOWN, audioInputProgress(source, 0))
        for (t in 2000L..6000 step 2000) {
            val frame = Frame(ByteArray(384000), 0, 384000, t)
            delegate.emit(frame)
            assertTrue(last === frame)
            assertEquals(if (t < 6000) AudioCaptureProgress.State.OBSERVING else AudioCaptureProgress.State.LOCAL_PROGRESS,
                audioInputProgress(source, t))
        }
        source.mute(); assertTrue(delegate.muted)
        val silence = Frame(ByteArray(384000), 0, 384000, 8000)
        delegate.emit(silence)
        assertTrue(last === silence)
        assertEquals(AudioCaptureProgress.State.LOCAL_PROGRESS, audioInputProgress(source, 8000))
        source.unMute(); assertTrue(!delegate.muted)
        assertEquals(AudioCaptureProgress.State.STALLED, audioInputProgress(source, 10000))
        source.stop()
        assertEquals(AudioCaptureProgress.State.UNKNOWN, audioInputProgress(source, 12000))
        source.release()
    }

    @Test fun lateCallbacksCannotCrossStopAndRestart() {
        val source = ObservedGameAudioSource(android.media.projection.MediaProjection())
        val delegate = InternalAudioSource.latest
        source.init(48000, true, false, false)
        var received = 0
        val sink = object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { received++ } }
        source.start(sink)
        val oldCallback = checkNotNull(delegate.callback)
        source.stop()
        source.start(sink)
        val frame = Frame(ByteArray(384000), 0, 384000, 0)
        oldCallback.inputPCMData(frame)
        assertEquals(0, received)
        delegate.emit(frame)
        assertEquals(1, received)
        source.stop()
    }
    @Test fun failedStartAttemptsDelegateCleanupAndRetiresTheCallback() {
        val source = ObservedGameAudioSource(android.media.projection.MediaProjection())
        val delegate = InternalAudioSource.latest
        source.init(48000, true, false, false); delegate.failStart = true
        var received = 0
        try {
            source.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) { received++ } })
            throw AssertionError("expected start failure")
        } catch (_: IllegalStateException) { }
        assertEquals(1, delegate.stopCount)
        source.stop() // owner cleanup after a failed start must not stop twice
        assertEquals(1, delegate.stopCount)
        assertTrue(!source.isRunning())
        delegate.emit(Frame(ByteArray(4), 0, 4, 0))
        assertEquals(0, received)
    }

    @Test fun failedCleanupIsReportedAndCanBeRetriedByTheOwner() {
        val projection = android.media.projection.MediaProjection()
        val source = ObservedGameAudioSource(projection)
        val delegate = InternalAudioSource.latest
        source.init(48000, true, false, false)
        delegate.failStart = true; delegate.failedStops = 1
        var failure: IllegalStateException? = null
        try { source.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) {} }) }
        catch (error: IllegalStateException) { failure = error }
        assertTrue(failure != null)
        assertEquals(1, failure!!.suppressed.size)
        assertTrue(projection.callbacks.isEmpty())
        assertTrue(!source.isRunning())
        source.stop()
        assertEquals(2, delegate.stopCount)
        assertTrue(!delegate.running)
    }

    @Test fun concurrentStopCannotBeOvertakenByInFlightDelegateStart() {
        val source = ObservedGameAudioSource(android.media.projection.MediaProjection())
        val delegate = InternalAudioSource.latest
        source.init(48000, true, false, false)
        val entered = java.util.concurrent.CountDownLatch(1)
        val resume = java.util.concurrent.CountDownLatch(1)
        val stopped = java.util.concurrent.CountDownLatch(1)
        delegate.entered = entered; delegate.resume = resume
        val starter = Thread { source.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) {} }) }
        starter.start(); assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val stopper = Thread { source.stop(); stopped.countDown() }
        stopper.start()
        try { assertTrue(!stopped.await(100, java.util.concurrent.TimeUnit.MILLISECONDS)) } finally { resume.countDown() }
        starter.join(5_000); stopper.join(5_000)
        assertTrue(stopped.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(!source.isRunning())
        assertEquals(1, delegate.stopCount)
        source.stop()
        assertEquals(1, delegate.stopCount)
    }
    @Test fun replacingGlobalProjectionStillUnregistersTheOldOwnerCallback() {
        val oldProjection = android.media.projection.MediaProjection()
        val old = ObservedGameAudioSource(oldProjection)
        old.init(48000, true, false, false)
        old.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) {} })
        assertEquals(1, oldProjection.callbacks.size)
        val newProjection = android.media.projection.MediaProjection()
        val replacement = ObservedGameAudioSource(newProjection) // upstream changes its global here
        old.stop()
        assertTrue(oldProjection.callbacks.isEmpty())
        replacement.init(48000, true, false, false)
        replacement.start(object : GetMicrophoneData { override fun inputPCMData(frame: Frame) {} })
        assertEquals(1, newProjection.callbacks.size)
        replacement.stop()
        assertTrue(newProjection.callbacks.isEmpty())
    }

}
