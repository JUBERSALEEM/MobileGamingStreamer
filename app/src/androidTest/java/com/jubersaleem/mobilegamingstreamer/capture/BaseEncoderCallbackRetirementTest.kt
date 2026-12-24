package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pedro.common.VideoCodec
import com.pedro.encoder.BaseEncoder
import com.pedro.encoder.CodecCallbackOwnership
import com.pedro.encoder.CodecErrorCallback
import com.pedro.encoder.Frame
import java.nio.ByteBuffer
import java.util.Collections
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
 * Deterministic behavioural instrumentation tests for the REAL BaseEncoder
 * callback/drain lifecycle, ownership leases and teardown ordering.
 *
 * Every race scenario observes (1) deterministic entry into the protected
 * operation, (2) retirement start from the production seam
 * [BaseEncoder.onRetirementStarted], and (3) release/teardown completion from
 * the fake codec and [BaseEncoder.getLastTeardownResult], all with bounded
 * waits. No timeout-based sleep is used as a correctness proof.
 *
 * Instrumentation only (Android runtime); not a physical-device video claim.
 */
@RunWith(AndroidJUnit4::class)
class BaseEncoderCallbackRetirementTest {
    private class FakeCodec(
        private val timeline: MutableList<String>,
        val onCheckBuffer: () -> Unit,
        val onDequeueInput: (() -> Unit)? = null,
        val onDequeueOutput: (() -> Unit)? = null
    ) : MediaCodec() {
        val callback = AtomicReference<MediaCodec.Callback?>(null)
        val handler = AtomicReference<Handler?>(null)
        val inputBuffers = arrayOf(ByteBuffer.allocateDirect(256))
        val outputBuffers = arrayOf(ByteBuffer.allocateDirect(256).apply { put(0, 0x65.toByte()) })
        val format: MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 64, 64)
        val started = AtomicBoolean(false)
        val released = AtomicBoolean(false)
        var dequeuedIndex = -1
        var dequeueOutputIndex = -1

        override fun setCallback(cb: MediaCodec.Callback, handler: Handler?) {
            callback.set(cb)
            this.handler.set(handler)
        }
        override fun start() {
            timeline.add("start")
            started.set(true)
        }
        override fun flush() { timeline.add("flush") }
        override fun stop() {
            timeline.add("stop")
            started.set(false)
        }
        override fun release() {
            timeline.add("release")
            released.set(true)
        }
        override fun getInputBuffer(index: Int): ByteBuffer = inputBuffers[index]
        override fun getOutputBuffer(index: Int): ByteBuffer = outputBuffers[index]
        override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) {
            timeline.add("queueInputBuffer")
        }
        override fun releaseOutputBuffer(index: Int, render: Boolean) {
            timeline.add("releaseOutputBuffer")
        }
        override fun dequeueInputBuffer(timeoutUs: Long): Int {
            onDequeueInput?.invoke()
            timeline.add("dequeueInputBuffer")
            return -1
        }
        override fun dequeueOutputBuffer(info: MediaCodec.BufferInfo, timeoutUs: Long): Int {
            onDequeueOutput?.invoke()
            timeline.add("dequeueOutputBuffer")
            val result = if (dequeuedIndex >= 0) dequeuedIndex else dequeueOutputIndex
            dequeuedIndex = -1
            dequeueOutputIndex = -1
            if (result >= 0) info.set(0, 4, 0, MediaCodec.BUFFER_FLAG_KEY_FRAME)
            return result
        }
        override fun getOutputFormat(): MediaFormat {
            timeline.add("getOutputFormat")
            return format
        }
    }

    private class TestEncoder(
        val timeline: MutableList<String>,
        val onRetirement: (() -> Unit)? = null,
        val quiescenceMs: Long? = null,
        val onCheckBuffer: () -> Unit = {},
        val onDequeueInput: (() -> Unit)? = null,
        val onDequeueOutput: (() -> Unit)? = null
    ) : BaseEncoder() {
        val inputDispatches = AtomicInteger()
        val outputDispatches = AtomicInteger()
        val formatDispatches = AtomicInteger()
        val sentFrames = AtomicInteger()
        val forwardedFormats = AtomicInteger()
        val stopImpCalls = AtomicInteger()
        val fake = FakeCodec(timeline, onCheckBuffer, onDequeueInput, onDequeueOutput)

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

        fun drainSynchronously() {
            @Suppress("UNCHECKED_CAST")
            val ownership = javaClass.superclass.getDeclaredField("callbackOwnership").also { it.isAccessible = true }
                .get(this) as CodecCallbackOwnership<MediaCodec>
            getDataFromEncoder(fake, ownership.currentGeneration())
        }

        fun stopNow() = stop(false)
        fun ownership(): CodecCallbackOwnership<MediaCodec> = getCallbackOwnership()
        fun installReplacement(): Pair<MediaCodec.Callback, FakeCodec> {
            val replacement = FakeCodec(timeline, onCheckBuffer)
            codec = replacement
            return prepareAsyncFor(replacement) to replacement
        }
        private fun prepareAsyncFor(target: FakeCodec): MediaCodec.Callback {
            setCallback()
            target.start()
            running = true
            return target.callback.get()!!
        }

        override fun onRetirementStarted(retiredGeneration: Long) {
            timeline.add("retirementStarted")
            onRetirement?.invoke()
        }
        override fun callbackQuiescenceMs(): Long = quiescenceMs ?: super.callbackQuiescenceMs()
        override fun reset(): Boolean = false
        override fun start(resetTs: Boolean) {}
        override fun stopImp() {
            stopImpCalls.incrementAndGet()
            timeline.add("stopImp")
        }
        override fun chooseEncoder(mime: String?): MediaCodecInfo? = null
        override fun getInputFrame(): Frame = Frame(ByteArray(16), 0, false, ImageFormat.NV21, 0L)
        override fun calculatePts(frame: Frame, presentTimeUs: Long): Long = 0L
        override fun checkBuffer(byteBuffer: ByteBuffer, bufferInfo: MediaCodec.BufferInfo): Boolean {
            onCheckBuffer()
            return true
        }
        override fun sendBuffer(byteBuffer: ByteBuffer, bufferInfo: MediaCodec.BufferInfo) {
            timeline.add("sendBuffer")
            sentFrames.incrementAndGet()
        }
        override fun formatChanged(mediaCodec: MediaCodec, mediaFormat: MediaFormat) {
            timeline.add("formatChanged")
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
    private fun timeline(): MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
    private fun await(latch: CountDownLatch, label: String) {
        assertTrue("Timed out waiting for $label", latch.await(5, TimeUnit.SECONDS))
    }
    private fun joinThread(thread: Thread, label: String) {
        thread.join(5_000L)
        assertFalse("Timed out joining $label", thread.isAlive)
    }
    private fun waitUntil(label: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("Timed out waiting for $label")
            Thread.sleep(5L)
        }
    }

    // ------------------------------------------------------------------
    // 1. Positive control: live codec still forwards all callback types
    // ------------------------------------------------------------------
    @Test fun currentCodecCallbacksRemainFunctionalAndForwardFrames() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = TestEncoder(tl)
        val cb = encoder.prepareAsync()
        cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo())
        cb.onOutputFormatChanged(encoder.fake, encoder.fake.format)
        assertEquals(1, encoder.outputDispatches.get())
        assertEquals(1, encoder.sentFrames.get())
        assertEquals(1, encoder.formatDispatches.get())
        assertEquals(0, encoder.stopImpCalls.get())
        assertFalse(encoder.fake.released.get())
        encoder.stopNow()
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertTrue(encoder.fake.released.get())
        assertEquals(1, encoder.stopImpCalls.get())
    }

    // ------------------------------------------------------------------
    // Race A: callbacks entering after retirement start are rejected
    // ------------------------------------------------------------------
    @Test fun raceA1_inputCallbackArrivingAfterRetirementStartIsRejected() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onInputBufferAvailable(encoder.fake, 0) }
        inFlight.start()
        await(entered, "input callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertFalse("codec must not be released while callback active", encoder.fake.released.get())
        val before = encoder.inputDispatches.get()
        cb.onInputBufferAvailable(encoder.fake, 0)
        assertEquals("late input callback was admitted", before, encoder.inputDispatches.get())
        release.countDown()
        joinThread(inFlight, "input callback")
        joinThread(stopper, "stop")
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertTrue(encoder.fake.released.get())
    }

    @Test fun raceA2_outputCallbackArrivingAfterRetirementStartIsRejected() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "output callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertFalse(encoder.fake.released.get())
        val framesBefore = encoder.sentFrames.get()
        cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo())
        assertEquals("late output callback forwarded a frame", framesBefore, encoder.sentFrames.get())
        release.countDown()
        joinThread(inFlight, "output callback")
        joinThread(stopper, "stop")
        assertTrue(encoder.fake.released.get())
    }

    @Test fun raceA3_formatCallbackArrivingAfterRetirementStartIsRejected() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "in-flight callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        cb.onOutputFormatChanged(encoder.fake, encoder.fake.format)
        assertEquals("late format callback forwarded format", 0, encoder.forwardedFormats.get())
        release.countDown()
        joinThread(inFlight, "in-flight callback")
        joinThread(stopper, "stop")
        assertTrue(encoder.fake.released.get())
    }

    @Test fun raceA4_errorCallbackArrivingAfterRetirementStartIsRejected() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val errorCalls = AtomicInteger()
        encoder.setEncoderErrorCallback(object : CodecErrorCallback {
            override fun onCodecError(type: com.pedro.encoder.utils.CodecUtil.CodecTypeError,
                e: MediaCodec.CodecException) { errorCalls.incrementAndGet() }
            override fun onEncodeError(type: com.pedro.encoder.utils.CodecUtil.CodecTypeError,
                e: IllegalStateException): Boolean { errorCalls.incrementAndGet(); return true }
        })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "in-flight callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        cb.onError(encoder.fake, MediaCodec.CodecException("late"))
        assertEquals("stale onError invoked recovery", 0, errorCalls.get())
        release.countDown()
        joinThread(inFlight, "in-flight callback")
        joinThread(stopper, "stop")
        assertTrue(encoder.fake.released.get())
    }

    // ------------------------------------------------------------------
    // Race B: already-admitted operations cannot forward after retirement
    // ------------------------------------------------------------------
    @Test fun raceB1_admittedOutputCallbackCannotForwardAfterRetirement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer"); retired.await(5, TimeUnit.SECONDS) })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        assertEquals(0, encoder.sentFrames.get())
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertFalse("stopImp ran under an admitted callback", tl.contains("stopImp"))
        assertFalse("codec released under an admitted callback", encoder.fake.released.get())
        release.countDown()
        joinThread(inFlight, "admitted callback")
        joinThread(stopper, "stop")
        assertEquals("stale frame forwarded after retirement", 0, encoder.sentFrames.get())
        assertTrue(tl.indexOf("stopImp") > tl.indexOf("releaseOutputBuffer"))
        assertTrue(tl.indexOf("release") > tl.indexOf("stopImp"))
    }

    @Test fun raceB2_admittedFormatCallbackCannotForwardAfterRetirement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val afterRetirement = AtomicBoolean(false)
        val encoder = object : TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") }) {
            override fun formatChanged(mediaCodec: MediaCodec, mediaFormat: MediaFormat) {
                if (afterRetirement.get()) forwardedFormats.incrementAndGet()
                formatDispatches.incrementAndGet()
            }
        }
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        afterRetirement.set(true)
        cb.onOutputFormatChanged(encoder.fake, encoder.fake.format)
        assertEquals("format forwarded after retirement", 0, encoder.forwardedFormats.get())
        release.countDown()
        joinThread(inFlight, "admitted callback")
        joinThread(stopper, "stop")
        assertEquals(0, encoder.sentFrames.get())
        assertTrue(encoder.fake.released.get())
    }

    @Test fun raceB3_admittedCallbackFailureCannotTriggerRecoveryAgainstReplacement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val errorCalls = AtomicInteger()
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        encoder.setEncoderErrorCallback(object : CodecErrorCallback {
            override fun onCodecError(type: com.pedro.encoder.utils.CodecUtil.CodecTypeError,
                e: MediaCodec.CodecException) { errorCalls.incrementAndGet() }
            override fun onEncodeError(type: com.pedro.encoder.utils.CodecUtil.CodecTypeError,
                e: IllegalStateException): Boolean { errorCalls.incrementAndGet(); return true }
        })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        // Replacement installed while old admitted callback is still inside checkBuffer.
        val (newCb, replacement) = encoder.installReplacement()
        newCb.onOutputFormatChanged(replacement, replacement.format)
        assertEquals(1, encoder.forwardedFormats.get())
        release.countDown()
        joinThread(inFlight, "admitted callback")
        joinThread(stopper, "stop")
        assertEquals("old callback triggered recovery", 0, errorCalls.get())
        assertEquals(0, encoder.stopImpCalls.get())
        assertFalse("replacement codec must not be released by old teardown", replacement.released.get())
        assertTrue("retired codec must be released", encoder.fake.released.get())
    }

    // ------------------------------------------------------------------
    // Synchronous drain: lease covers entire dequeue/codec access
    // ------------------------------------------------------------------
    @Test fun syncDequeue1_inputDequeueInFlightBlocksCodecRelease() {
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onDequeueInput = { entered.countDown(); await(release, "dequeueInputBuffer") })
        encoder.setCallback()
        encoder.fake.start()
        encoder.running = true
        val drain = Thread { encoder.drainSynchronously() }
        drain.start()
        await(entered, "dequeueInputBuffer entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertFalse("codec released during in-flight dequeueInputBuffer", encoder.fake.released.get())
        assertFalse("flush ran during in-flight dequeueInputBuffer", tl.contains("flush"))
        assertFalse("stopImp ran during in-flight dequeueInputBuffer", tl.contains("stopImp"))
        release.countDown()
        joinThread(drain, "synchronous drain")
        joinThread(stopper, "stop")
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertTrue(tl.indexOf("dequeueInputBuffer") < tl.indexOf("stopImp"))
        assertTrue(tl.indexOf("stopImp") < tl.indexOf("release"))
    }

    @Test fun syncDequeue2_outputDequeueInFlightBlocksCodecRelease() {
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onDequeueOutput = { entered.countDown(); await(release, "dequeueOutputBuffer") })
        encoder.setCallback()
        encoder.fake.start()
        encoder.running = true
        val drain = Thread { encoder.drainSynchronously() }
        drain.start()
        await(entered, "dequeueOutputBuffer entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertFalse("codec released during in-flight dequeueOutputBuffer", encoder.fake.released.get())
        assertFalse("flush ran during in-flight dequeueOutputBuffer", tl.contains("flush"))
        release.countDown()
        joinThread(drain, "synchronous drain")
        joinThread(stopper, "stop")
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertTrue(tl.indexOf("dequeueOutputBuffer") < tl.indexOf("stopImp"))
        assertTrue(tl.indexOf("stopImp") < tl.indexOf("release"))
    }

    @Test fun syncDequeue3_synchronousDrainDoesNotForwardStaleMedia() {
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        encoder.setCallback()
        encoder.fake.start()
        encoder.running = true
        encoder.fake.dequeueOutputIndex = 0
        val drain = Thread { encoder.drainSynchronously() }
        drain.start()
        await(entered, "synchronous drain output entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertEquals(0, encoder.sentFrames.get())
        release.countDown()
        joinThread(drain, "synchronous drain")
        joinThread(stopper, "stop")
        assertEquals("stale media forwarded by synchronous drain", 0, encoder.sentFrames.get())
        assertTrue(encoder.fake.released.get())
    }

    // ------------------------------------------------------------------
    // Teardown ordering and fail-closed quiescence
    // ------------------------------------------------------------------
    @Test fun teardownOrdering_stopImpAndReleaseFollowQuiescence() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer"); tl.add("callbackExit") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        assertEquals("stopImp must wait for quiescence", 0, encoder.stopImpCalls.get())
        assertFalse(tl.contains("flush"))
        assertFalse(tl.contains("stop"))
        assertFalse(tl.contains("release"))
        release.countDown()
        joinThread(inFlight, "admitted callback")
        joinThread(stopper, "stop")
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertEquals(1, encoder.stopImpCalls.get())
        assertTrue("stopImp must follow admitted callback exit",
            tl.indexOf("stopImp") > tl.indexOf("callbackExit"))
        assertTrue(tl.indexOf("release") > tl.indexOf("stopImp"))
        assertTrue(encoder.fake.released.get())
    }

    @Test fun quiescenceTimeoutFailsClosedAndDefersTeardown() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val encoder = TestEncoder(tl, quiescenceMs = 80L, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        await(retired, "retirement start")
        joinThread(stopper, "stop")
        assertEquals("TIMED_OUT", encoder.lastTeardownResult)
        assertFalse("must not release codec on quiescence timeout", encoder.fake.released.get())
        assertEquals(0, encoder.stopImpCalls.get())
        assertFalse(tl.contains("flush"))
        release.countDown()
        joinThread(inFlight, "admitted callback")
        assertEquals("DEFERRED_QUIESCENT", waitForTeardown(encoder))
        assertTrue(encoder.fake.released.get())
        assertEquals(1, encoder.stopImpCalls.get())
    }

    @Test fun quiescenceInterruptionFailsClosedAndPreservesInterruptFlag() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val interruptedFlag = AtomicBoolean(false)
        val encoder = TestEncoder(tl, quiescenceMs = 5_000L, onRetirement = { retired.countDown() },
            onCheckBuffer = { entered.countDown(); await(release, "checkBuffer") })
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "admitted callback entry")
        val stopper = Thread {
            encoder.stopNow()
            interruptedFlag.set(Thread.currentThread().isInterrupted)
        }
        stopper.start()
        await(retired, "retirement start")
        stopper.interrupt()
        joinThread(stopper, "stop")
        assertEquals("INTERRUPTED", encoder.lastTeardownResult)
        assertTrue("interrupt flag must be preserved", interruptedFlag.get())
        assertFalse("must not release codec on interruption", encoder.fake.released.get())
        assertFalse(tl.contains("flush"))
        release.countDown()
        joinThread(inFlight, "admitted callback")
        assertEquals("DEFERRED_QUIESCENT", waitForTeardown(encoder))
        assertTrue(encoder.fake.released.get())
    }

    // ------------------------------------------------------------------
    // Re-entrant stop, concurrent stop and replacement safety
    // ------------------------------------------------------------------
    @Test fun reentrantStopFromAdmittedCallbackDefersTeardownUntilCallbackExits() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val retired = CountDownLatch(1)
        val releasedInsideCallback = AtomicBoolean(true)
        lateinit var encoder: TestEncoder
        encoder = object : TestEncoder(tl, onRetirement = { retired.countDown() },
            onCheckBuffer = {
                entered.countDown()
                await(release, "checkBuffer")
                encoder.stopNow()
                releasedInsideCallback.set(fake.released.get())
                retired.await(5, TimeUnit.SECONDS)
                assertFalse("codec must not be released while re-entrant callback holds lease", fake.released.get())
            }) {}
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
        inFlight.start()
        await(entered, "re-entrant callback entry")
        release.countDown()
        await(retired, "retirement start")
        joinThread(inFlight, "re-entrant callback")
        assertFalse("codec was released underneath re-entrant callback", releasedInsideCallback.get())
        assertEquals("DEFERRED_QUIESCENT", waitForTeardown(encoder))
        assertTrue(encoder.fake.released.get())
        assertEquals(1, encoder.stopImpCalls.get())
    }

    @Test fun concurrentStopCallsPerformExactlyOneTeardown() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = TestEncoder(tl)
        val cb = encoder.prepareAsync()
        val done = CountDownLatch(6)
        repeat(3) {
            Thread {
                repeat(20) { cb.onOutputBufferAvailable(encoder.fake, 0, bufferInfo()) }
                done.countDown()
            }.start()
        }
        repeat(3) {
            Thread { encoder.stopNow(); done.countDown() }.start()
        }
        assertTrue("Concurrent stop/callback deadlock", done.await(8, TimeUnit.SECONDS))
        assertTrue(encoder.fake.released.get())
        assertEquals("teardown must run exactly once", 1, encoder.stopImpCalls.get())
    }

    @Test fun oldCallbackAfterReplacementNeverTouchesReplacementOrForwardsData() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val first = TestEncoder(tl)
        val oldCb = first.prepareAsync()
        first.stopNow()
        assertEquals("QUIESCENT", first.lastTeardownResult)
        val second = TestEncoder(tl)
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

    private fun waitForTeardown(encoder: TestEncoder): String {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (encoder.lastTeardownResult != "DEFERRED_QUIESCENT") {
            if (System.nanoTime() > deadline) fail("Deferred teardown did not complete: ${encoder.lastTeardownResult}")
            Thread.sleep(5L)
        }
        return encoder.lastTeardownResult
    }
}
