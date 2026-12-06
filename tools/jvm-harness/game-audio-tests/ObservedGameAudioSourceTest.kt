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
}
