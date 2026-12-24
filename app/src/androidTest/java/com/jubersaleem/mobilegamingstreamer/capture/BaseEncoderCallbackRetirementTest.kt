package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pedro.common.VideoCodec
import com.pedro.encoder.BaseEncoder
import com.pedro.encoder.Frame
import com.pedro.encoder.utils.CodecUtil
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behavioural instrumentation tests for the ACTUAL BaseEncoder callback
 * dispatch and retirement paths: all four async MediaCodec.Callback methods,
 * synchronous getDataFromEncoder(), inputAvailable/outputAvailable downstream
 * checks, format/frame forwarding, replacement codecs and concurrent stop().
 *
 * A deterministic fake MediaCodec subclass supplies controlled callback
 * ordering without requiring hardware codec availability. Instrumentation
 * only (Android runtime); not a physical-device video-quality proof.
 */
@RunWith(AndroidJUnit4::class)
class BaseEncoderCallbackRetirementTest {
    private class FakeCodec : MediaCodec() {
        val callback = AtomicReference<MediaCodec.Callback?>(null)
        val handler = AtomicReference<Handler?>(null)
        val inputBuffers = arrayOf(ByteBuffer.allocateDirect(256))
        val outputBuffers = arrayOf(ByteBuffer.allocateDirect(256).apply { put(0, 0x65.toByte()) })
        val format: MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 64, 64)
        val started = AtomicBoolean(false)
        val released = AtomicBoolean(false)
        var onCheckBuffer: () -> Unit = {}
        var dequeuedIndex = -1

        override fun setCallback(cb: MediaCodec.Callback, handler: Handler?) {
            callback.set(cb)
            this.handler.set(handler)
        }
        override fun start() { started.set(true) }
        override fun flush() {}
        override fun stop() { started.set(false) }
        override fun release() { released.set(true) }
        override fun getInputBuffer(index: Int): ByteBuffer = inputBuffers[index]
        override fun getOutputBuffer(index: Int): ByteBuffer = outputBuffers[index]
        override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) {}
        override fun releaseOutputBuffer(index: Int, render: Boolean) {}
        override fun dequeueInputBuffer(timeoutUs: Long): Int = -1
        override fun dequeueOutputBuffer(info: MediaCodec.BufferInfo, timeoutUs: Long): Int {
            val result = dequeuedIndex
            dequeuedIndex = -1
            if (result >= 0) {
                info.set(0, 4, 0, MediaCodec.BUFFER_FLAG_KEY_FRAME)
            }
            return result
        }
        override fun getOutputFormat(): MediaFormat = format
    }

    private class TestEncoder(
        private val onCheckBuffer: () -> Unit = {}
    ) : BaseEncoder() {
        val inputDispatches = AtomicInteger()
        val outputDispatches = AtomicInteger()
        val formatDispatches = AtomicInteger()
        val sentFrames = AtomicInteger()
        val forwardedFormats = AtomicInteger()
        val fake = FakeCodec().also { it.onCheckBuffer = onCheckBuffer }

        init {
            type = VideoCodec.H264
            codec = fake
            isBufferMode = true
        }

        fun prepareAsync(): MediaCodec.Callback {
            setCallback()
            fake.start()
            running = true
            return fake.callback.get()!!
        }

        /** Synchronous drain dispatch uses the same ownership token as setCallback(). */
        fun drainSynchronously() {
            @Suppress("UNCHECKED_CAST")
            val ownership = javaClass.superclass.getDeclaredField("callbackOwnership").also { it.isAccessible = true }
                .get(this) as com.pedro.encoder.CodecCallbackOwnership<MediaCodec>
            getDataFromEncoder(fake, ownership.currentGeneration())
        }

        fun stopNow() = stop(false)

        override fun reset(): Boolean = false
        override fun start(resetTs: Boolean) {}
        override fun stopImp() {}
        override fun chooseEncoder(mime: String?): MediaCodecInfo? = null
        override fun getInputFrame(): Frame =
            Frame(ByteArray(16), 0, false, ImageFormat.NV21, 0L)
        override fun calculatePts(frame: Frame, presentTimeUs: Long): Long = 0L
        override fun checkBuffer(byteBuffer: ByteBuffer, bufferInfo: MediaCodec.BufferInfo): Boolean {
            fake.onCheckBuffer()
            return true
        }
        override fun sendBuffer(byteBuffer: ByteBuffer, bufferInfo: MediaCodec.BufferInfo) {
            sentFrames.incrementAndGet()
        }
        override fun formatChanged(mediaCodec: MediaCodec, mediaFormat: MediaFormat) {
            formatDispatches.incrementAndGet()
            forwardedFormats.incrementAndGet()
        }
        override fun inputAvailable(mediaCodec: MediaCodec, inBufferIndex: Int) {
            inputDispatches.incrementAndGet()
            super.inputAvailable(mediaCodec, inBufferIndex)
        }
        override fun outputAvailable(mediaCodec: MediaCodec, outBufferIndex: Int,
            bufferInfo: MediaCodec.BufferInfo) {
            outputDispatches.incrementAndGet()
            super.outputAvailable(mediaCodec, outBufferIndex, bufferInfo)
        }
    }

    private fun asyncAvailable(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
    private fun bufferInfo(): MediaCodec.BufferInfo = MediaCodec.BufferInfo().apply {
        set(0, 4, 0, MediaCodec.BUFFER_FLAG_KEY_FRAME)
    }

    @Test fun currentCodecCallbacksRemainFunctionalAndForwardFrames() {
        assumeTrue(asyncAvailable())
        val encoder = TestEncoder()
        val cb = encoder.prepareAsync()
        cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo())
        cb.onOutputFormatChanged(encoder.fake, encoder.fake.format)
        assertEquals(1, encoder.outputDispatches.get())
        assertEquals(1, encoder.sentFrames.get())
        assertEquals(1, encoder.formatDispatches.get())
        encoder.stopNow()
    }

    @Test fun callbackEnteringAfterStopBeginsIsRejected() {
        assumeTrue(asyncAvailable())
        val releaseStop = CountDownLatch(1)
        val stopStarted = CountDownLatch(1)
        val holdCheck = CountDownLatch(1)
        val encoder = TestEncoder(onCheckBuffer = { holdCheck.await(3, TimeUnit.SECONDS) })
        val cb = encoder.prepareAsync()
        val stopper = Thread {
            stopStarted.countDown()
            releaseStop.await(3, TimeUnit.SECONDS)
            encoder.stopNow()
        }
        stopper.start()
        assertTrue(stopStarted.await(3, TimeUnit.SECONDS))
        // Admit one callback that will block inside checkBuffer, then let stop begin.
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        while (encoder.outputDispatches.get() == 0) Thread.yield()
        releaseStop.countDown()
        // A second callback arriving AFTER stop() began (before quiescence) must be rejected.
        val late = CountDownLatch(1)
        val lateThread = Thread {
            cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo())
            cb.onOutputFormatChanged(encoder.fake, encoder.fake.format)
            cb.onError(encoder.fake, MediaCodec.CodecException("late"))
            late.countDown()
        }
        lateThread.start()
        assertTrue(late.await(3, TimeUnit.SECONDS))
        holdCheck.countDown()
        inFlight.join(3_000L)
        stopper.join(3_000L)
        assertEquals(1, encoder.outputDispatches.get())
        assertEquals(0, encoder.forwardedFormats.get())
        assertTrue("Late callback forwarded a stale frame", encoder.sentFrames.get() <= 1)
    }

    @Test fun admittedCallbackBeforeStopCannotForwardAfterRetirement() {
        assumeTrue(asyncAvailable())
        val enteredCheck = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val retirementBegan = AtomicBoolean(false)
        val encoder = TestEncoder(onCheckBuffer = {
            enteredCheck.countDown()
            releaseCheck.await(5, TimeUnit.SECONDS)
            retirementBegan.set(true)
        })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        assertTrue(enteredCheck.await(3, TimeUnit.SECONDS))
        val framesBeforeRetirement = encoder.sentFrames.get()
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        releaseCheck.countDown()
        assertTrue(stopper.join(5_000L) || !stopper.isAlive)
        inFlight.join(5_000L)
        assertTrue(retirementBegan.get())
        assertEquals("Stale frame forwarded after retirement", framesBeforeRetirement, encoder.sentFrames.get())
    }

    @Test fun oldOutputAndFormatCallbacksAfterReplacementAreIgnored() {
        assumeTrue(asyncAvailable())
        val first = TestEncoder()
        val oldCb = first.prepareAsync()
        first.stopNow()
        val second = TestEncoder()
        val newCb = second.prepareAsync()
        oldCb.onOutputBufferAvailable(first.fake, 0, bufferInfo())
        oldCb.onOutputFormatChanged(first.fake, first.fake.format)
        oldCb.onInputBufferAvailable(first.fake, 0)
        assertEquals(0, first.outputDispatches.get())
        assertEquals(0, first.formatDispatches.get())
        assertEquals(0, first.inputDispatches.get())
        newCb.onOutputBufferAvailable(second.fake, 0, bufferInfo())
        newCb.onOutputFormatChanged(second.fake, second.fake.format)
        assertEquals(1, second.outputDispatches.get())
        assertEquals(1, second.formatDispatches.get())
        second.stopNow()
    }

    @Test fun synchronousDrainResultRacingWithRetirementNeverForwardsStaleMedia() {
        val enteredCheck = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val encoder = TestEncoder(onCheckBuffer = {
            enteredCheck.countDown()
            releaseCheck.await(5, TimeUnit.SECONDS)
        })
        encoder.setCallback()
        encoder.fake.start()
        encoder.running = true
        encoder.fake.dequeuedIndex = 0
        val drain = Thread { encoder.drainSynchronously() }
        drain.start()
        assertTrue(enteredCheck.await(3, TimeUnit.SECONDS))
        val framesBefore = encoder.sentFrames.get()
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        releaseCheck.countDown()
        assertTrue(stopper.join(5_000L) || !stopper.isAlive)
        drain.join(5_000L)
        assertEquals(framesBefore, encoder.sentFrames.get())
    }

    @Test fun concurrentStopAndCallbackBurstDoesNotDeadlock() {
        assumeTrue(asyncAvailable())
        val encoder = TestEncoder()
        val cb = encoder.prepareAsync()
        val done = CountDownLatch(6)
        repeat(3) {
            Thread {
                repeat(20) { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
                done.countDown()
            }.start()
        }
        repeat(3) {
            Thread {
                encoder.stopNow()
                done.countDown()
            }.start()
        }
        assertTrue("Concurrent stop/callback deadlock", done.await(8, TimeUnit.SECONDS))
    }
}
