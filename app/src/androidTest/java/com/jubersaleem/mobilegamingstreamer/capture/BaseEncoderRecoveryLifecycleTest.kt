package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pedro.common.AudioCodec
import com.pedro.common.VideoCodec
import com.pedro.encoder.BaseEncoder
import com.pedro.encoder.CodecCallbackOwnership
import com.pedro.encoder.CodecErrorCallback
import com.pedro.encoder.Frame
import com.pedro.encoder.utils.CodecUtil
import java.nio.ByteBuffer
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Deterministic behavioural instrumentation tests for the two-stage recovery
 * ownership lifecycle in the REAL BaseEncoder. Every scenario observes exact
 * codec/generation ownership, callback/recovery entry, retirement or recovery
 * reservation, lease release, teardown start/completion, replacement startup
 * and exactly-once cleanup with bounded waits.
 *
 * Instrumentation only (Android runtime); not a physical-device video claim.
 */
private class RecoveryFakeCodecState(
    val timeline: MutableList<String>,
    val name: String,
    val onCheckBuffer: () -> Unit = {}
) {
    val callback = AtomicReference<MediaCodec.Callback?>(null)
    val handler = AtomicReference<Handler?>(null)
    val inputBuffers = arrayOf(ByteBuffer.allocateDirect(256))
    val outputBuffers = arrayOf(ByteBuffer.allocateDirect(256).apply { put(0, 0x65.toByte()) })
    val format: MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 64, 64)
    val released = AtomicBoolean(false)
    val releaseCount = AtomicInteger()
    val started = AtomicBoolean(false)
    var outputFailure: IllegalStateException? = null
    var inputFailure: IllegalStateException? = null
}

private val recoveryFakeStates = Collections.synchronizedMap(IdentityHashMap<MediaCodec, RecoveryFakeCodecState>())
private val MediaCodec.recoveryFake: RecoveryFakeCodecState get() = recoveryFakeStates[this]!!

private fun RecoveryFakeCodec(
    timeline: MutableList<String>,
    name: String,
    onCheckBuffer: () -> Unit = {}
): MediaCodec {
    val state = RecoveryFakeCodecState(timeline, name, onCheckBuffer)
    val codec = Mockito.mock(MediaCodec::class.java)
    recoveryFakeStates[codec] = state
    Mockito.doAnswer { inv ->
        state.callback.set(inv.getArgument(0)); state.handler.set(inv.getArgument(1)); null
    }.`when`(codec).setCallback(any(), any())
    Mockito.doAnswer { inv ->
        timeline.add("$name:start"); state.started.set(true); null
    }.`when`(codec).start()
    Mockito.doAnswer { inv -> timeline.add("$name:flush"); null }.`when`(codec).flush()
    Mockito.doAnswer { inv ->
        timeline.add("$name:stop"); state.started.set(false); null
    }.`when`(codec).stop()
    Mockito.doAnswer { inv ->
        timeline.add("$name:release"); state.released.set(true); state.releaseCount.incrementAndGet(); null
    }.`when`(codec).release()
    Mockito.doAnswer { inv ->
        state.inputFailure?.let { throw it }
        state.inputBuffers[inv.getArgument<Int>(0)]
    }.`when`(codec).getInputBuffer(anyInt())
    Mockito.doAnswer { inv ->
        state.outputFailure?.let { throw it }
        state.outputBuffers[inv.getArgument<Int>(0)]
    }.`when`(codec).getOutputBuffer(anyInt())
    Mockito.doAnswer { inv ->
        timeline.add("$name:queueInputBuffer"); null
    }.`when`(codec).queueInputBuffer(anyInt(), anyInt(), anyInt(), anyLong(), anyInt())
    Mockito.doAnswer { inv ->
        timeline.add("$name:releaseOutputBuffer"); null
    }.`when`(codec).releaseOutputBuffer(anyInt(), anyBoolean())
    Mockito.doAnswer { -1 }.`when`(codec).dequeueInputBuffer(anyLong())
    Mockito.doAnswer { -1 }.`when`(codec).dequeueOutputBuffer(any(), anyLong())
    Mockito.doAnswer { state.format }.`when`(codec).getOutputFormat()
    return codec
}

private fun recoveryCodecException(message: String, recoverable: Boolean = false,
    transient: Boolean = false): MediaCodec.CodecException =
    Mockito.mock(MediaCodec.CodecException::class.java).also {
        Mockito.`when`(it.isRecoverable).thenReturn(recoverable)
        Mockito.`when`(it.isTransient).thenReturn(transient)
        Mockito.`when`(it.message).thenReturn(message)
    }

@RunWith(AndroidJUnit4::class)
class BaseEncoderRecoveryLifecycleTest {
    private open class RecoveryEncoder(
        val timeline: MutableList<String>,
        val onRecoveryStage2: (() -> Unit)? = null,
        val onRetirement: ((Long) -> Unit)? = null,
        val quiescenceMs: Long? = null,
        val failPreparation: Boolean = false,
        val audioMode: Boolean = false,
        val onCheckBuffer: () -> Unit = {},
        val ownershipRef: AtomicReference<CodecCallbackOwnership<MediaCodec>>? = null
    ) : BaseEncoder() {
        val initial = RecoveryFakeCodec(timeline, "initial", onCheckBuffer)
        val replacements = Collections.synchronizedList(mutableListOf<MediaCodec>())
        val partialCodecs = Collections.synchronizedList(mutableListOf<MediaCodec>())
        val resetCalls = AtomicInteger()
        val stopImpCalls = AtomicInteger()
        val sentFrames = AtomicInteger()
        val forwardedFormats = AtomicInteger()

        init {
            ownershipRef?.set(getCallbackOwnership())
            if (audioMode) {
                type = AudioCodec.AAC
                typeError = CodecUtil.CodecTypeError.AUDIO_CODEC
            } else {
                type = VideoCodec.H264
                typeError = CodecUtil.CodecTypeError.VIDEO_CODEC
            }
            codec = initial
            isBufferMode = true
        }

        fun ownership(): CodecCallbackOwnership<MediaCodec> = getCallbackOwnership()
        var isRunning: Boolean get() = running; set(value) { running = value }
        fun isRecoveryExecutorStopped(): Boolean = isRecoveryExecutorShutdown()
        fun activeRecoveryTasks(): Int = activeRecoveryTaskCount()
        fun isPrepared(): Boolean = prepared
        fun prepareAsync(): MediaCodec.Callback {
            setCallback()
            initial.start()
            running = true
            return initial.recoveryFake.callback.get()!!
        }
        fun stopNow() = stop(false)
        fun releaseNow() = release()
        fun generationOfInitial(): Long = ownership().currentGeneration()

        override fun reset(): Boolean {
            resetCalls.incrementAndGet()
            timeline.add("resetStart")
            stopForReset()
            if (failPreparation) {
                val partial = RecoveryFakeCodec(timeline, "partial", onCheckBuffer)
                partialCodecs.add(partial)
                codec = partial
                prepared = false
                timeline.add("resetFailed")
                return false
            }
            val replacement = RecoveryFakeCodec(timeline, "replacement-${resetCalls.get()}", onCheckBuffer)
            replacements.add(replacement)
            codec = replacement
            // Registers the new generation BEFORE codec.setCallback/configure/start.
            try {
                setCallback()
            } catch (error: IllegalStateException) {
                releaseUnpreparedCodec(replacement)
                throw error
            }
            restart()
            timeline.add("resetComplete")
            return true
        }
        override fun onRecoveryStarted(failingCodec: MediaCodec, failingGeneration: Long, action: String) {
            timeline.add("recoveryStage2:$action:leases=${ownership().activeExecutionCount()}")
            onRecoveryStage2?.invoke()
        }
        override fun onRetirementStarted(retiredGeneration: Long) {
            timeline.add("retirementStarted:$retiredGeneration")
            onRetirement?.invoke(retiredGeneration)
        }
        override fun callbackQuiescenceMs(): Long = quiescenceMs ?: super.callbackQuiescenceMs()
        override fun start(resetTs: Boolean) {}
        override fun stopImp() { stopImpCalls.incrementAndGet(); timeline.add("stopImp") }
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
            forwardedFormats.incrementAndGet()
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

    private fun triggerFailure(encoder: RecoveryEncoder, cb: MediaCodec.Callback,
        codec: MediaCodec, error: IllegalStateException, generation: Long) {
        assertTrue("failure must be bound to current codec/generation",
            encoder.ownership().owns(codec, generation))
        codec.recoveryFake.outputFailure = error
        cb.onOutputBufferAvailable(codec, 0, bufferInfo())
    }

    // 1. Recoverable CodecException -> reset + replacement with new generation
    @Test fun recoverableCodecExceptionInitiatesRecoveryAndStartsReplacement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        await(recoveryDone, "replacement startup")
        assertEquals("RECOVERED", encoder.lastRecoveryResult)
        assertEquals(1, encoder.resetCalls.get())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        assertEquals(1, encoder.replacements.size)
        val replacement = encoder.replacements[0]
        assertSame(replacement, encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > oldGen)
        assertTrue(replacement.recoveryFake.started.get())
        assertTrue(tl.indexOf("initial:release") < tl.indexOf("replacement-${encoder.resetCalls.get()}:start"))
        encoder.releaseNow()
    }

    // 2. Ordinary IllegalStateException -> onEncodeError policy + reset + replacement
    @Test fun ordinaryIllegalStateExceptionInitiatesRecoveryAndStartsReplacement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val errorCallbackCalls = AtomicInteger()
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        encoder.setEncoderErrorCallback(object : CodecErrorCallback {
            override fun onCodecError(type: CodecUtil.CodecTypeError, e: MediaCodec.CodecException) {}
            override fun onEncodeError(type: CodecUtil.CodecTypeError, e: IllegalStateException): Boolean {
                errorCallbackCalls.incrementAndGet()
                return true
            }
        })
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, IllegalStateException("ordinary"), oldGen)
        await(recoveryDone, "replacement startup")
        assertEquals(1, errorCallbackCalls.get())
        assertEquals("RECOVERED", encoder.lastRecoveryResult)
        assertEquals(1, encoder.resetCalls.get())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertSame(encoder.replacements[0], encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > oldGen)
        encoder.releaseNow()
    }

    // 3. Old execution lease is released before Stage 2 / teardown waits
    @Test fun recoveryReleasesOldLeaseBeforeWaitingForTeardown() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val leasesAtStage2 = AtomicInteger(-1)
        val recoveryDone = CountDownLatch(1)
        val ownershipRef = AtomicReference<CodecCallbackOwnership<MediaCodec>>()
        val encoder = object : RecoveryEncoder(tl,
            onRecoveryStage2 = { leasesAtStage2.set(ownershipRef.get().activeExecutionCount()) },
            ownershipRef = ownershipRef) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, IllegalStateException("lease-order"), oldGen)
        await(recoveryDone, "replacement startup")
        assertEquals("lease must be released before Stage 2", 0, leasesAtStage2.get())
        assertTrue("teardown must start after Stage 2",
            tl.indexOf("recoveryStage2:RESET:leases=0") < tl.indexOf("initial:release"))
        assertEquals(1, encoder.ownership().activeExecutionCount())
        encoder.releaseNow()
    }

    // 4. Recovery must not wait on deferred cleanup that waits for the recovery caller's lease
    @Test fun recoveryDoesNotWaitOnDeferredCleanupHoldingItsLease() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, quiescenceMs = 80L, onCheckBuffer = {
            entered.countDown()
            await(releaseCheck, "checkBuffer release")
            throw IllegalStateException("failure from admitted callback")
        }) {}
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        // Admitted callback owns a lease and will fail after retirement starts.
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo()) }
        inFlight.start()
        try {
        await(entered, "admitted callback entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        // Deferred cleanup now waits indefinitely for the callback's lease.
        waitUntil("deferred cleanup waiting for admitted lease") {
            encoder.lastTeardownResult == "TIMED_OUT"
        }
        assertFalse("codec must not be released under active lease", encoder.initial.recoveryFake.released.get())
        val leasesBefore = encoder.ownership().activeExecutionCount()
        assertEquals(1, leasesBefore)
        // Retirement invalidated admission for this exact codec/generation,
        // while the already-admitted lease remains active and protected.
        assertTrue("original generation must be positive", oldGen > 0L)
        assertFalse("retirement must invalidate admission", encoder.ownership().owns(encoder.initial, oldGen))
        assertEquals("retired generation must reject new leases", 0L,
            encoder.ownership().beginExecution(encoder.initial, oldGen))
        assertEquals("admitted lease must remain active until the callback exits", 1,
            encoder.ownership().activeExecutionCount())
        releaseCheck.countDown()
        joinThread(inFlight, "failing admitted callback")
        joinThread(stopper, "stop")
        // Stage 1 sees the generation was retired by stop() and rejects the
        // stale recovery immediately, never waiting on deferred cleanup.
        assertEquals("IGNORED_RETIRED", encoder.lastRecoveryResult)
        assertEquals(0, encoder.resetCalls.get())
        waitUntil("deferred teardown completion") {
            encoder.lastTeardownResult == "DEFERRED_QUIESCENT"
        }
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        assertEquals(0, encoder.ownership().activeExecutionCount())
        assertNull(encoder.ownership().currentInstance())
        } finally { releaseCheck.countDown() }
    }

    // 5. Stale recovery request cannot reset a replacement codec
    @Test fun staleRecoveryCannotResetReplacement() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        await(recoveryDone, "replacement startup")
        val replacement = encoder.replacements[0]
        val newGen = encoder.ownership().currentGeneration()
        val replacementCb = replacement.recoveryFake.callback.get()!!
        // Old callback/failure replay against the retired generation.
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        cb.onOutputFormatChanged(encoder.initial, encoder.initial.recoveryFake.format)
        assertEquals("stale recovery reset replacement", 1, encoder.resetCalls.get())
        assertEquals("RECOVERED", encoder.lastRecoveryResult)
        assertSame(replacement, encoder.ownership().currentInstance())
        assertEquals(newGen, encoder.ownership().currentGeneration())
        // Replacement itself works normally.
        replacementCb.onOutputFormatChanged(replacement, replacement.recoveryFake.format)
        assertEquals(1, encoder.forwardedFormats.get())
        encoder.releaseNow()
    }

    // 6. Two failures from the same old generation => at most one recovery
    @Test fun twoFailuresFromSameOldGenerationTriggerAtMostOneRecovery() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        encoder.initial.recoveryFake.outputFailure = IllegalStateException("first")
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        await(recoveryDone, "single replacement startup")
        waitUntil("second failure rejected") {
            encoder.lastRecoveryResult == "ALREADY_RECOVERED_OR_STALE" ||
                encoder.lastRecoveryResult == "IGNORED_RETIRED"
        }
        assertEquals(1, encoder.resetCalls.get())
        assertEquals(1, encoder.replacements.size)
        assertSame(encoder.replacements[0], encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > oldGen)
        encoder.releaseNow()
    }

    // 7. Application stop racing recovery has one safe lifecycle outcome
    @Test fun applicationStopRacingRecoveryHasOneSafeOutcome() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val stage2 = CountDownLatch(1)
        val go = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, onRecoveryStage2 = { stage2.countDown(); await(go, "race go") }) {
            override fun reset(): Boolean {
                val result = super.reset()
                tl.add("resetOutcome=$result")
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        encoder.initial.recoveryFake.outputFailure = recoveryCodecException("recoverable test error", recoverable = true, transient = false)
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        await(stage2, "recovery Stage 2 entry")
        val stopper = Thread { encoder.stopNow() }
        stopper.start()
        try {
        go.countDown()
        joinThread(stopper, "application stop")
        waitUntil("recovery settles") {
            encoder.lastRecoveryResult == "RECOVERED" ||
                encoder.lastRecoveryResult == "ABORTED_LIFECYCLE_CHANGED" ||
                encoder.lastRecoveryResult == "ABORTED_STOP_AFTER_PREPARE"
        }
        // Safe outcome: either recovery won and stop tore down its replacement,
        // or stop won and recovery aborted with no replacement.
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        for (replacement in encoder.replacements) {
            assertTrue("every created codec must be released", replacement.recoveryFake.released.get())
            assertEquals(1, replacement.recoveryFake.releaseCount.get())
        }
        assertNull("no live codec generation after stop", encoder.ownership().currentInstance())
        assertFalse(encoder.isRunning)
        assertTrue("stopEpoch must be observable via honest recovery status",
            encoder.lastRecoveryResult == "RECOVERED" ||
                encoder.lastRecoveryResult == "ABORTED_LIFECYCLE_CHANGED" ||
                encoder.lastRecoveryResult == "ABORTED_STOP_AFTER_PREPARE")
        assertTrue(oldGen > 0L)
        } finally { go.countDown() }
    }

    // 8. Release racing recovery cannot leak or double-release a codec
    @Test fun releaseRacingRecoveryCannotLeakOrDoubleRelease() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val stage2 = CountDownLatch(1)
        val go = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, onRecoveryStage2 = { stage2.countDown(); await(go, "release go") }) {
            override fun reset(): Boolean {
                val result = super.reset()
                tl.add("resetOutcome=$result")
                return result
            }
        }
        val cb = encoder.prepareAsync()
        encoder.initial.recoveryFake.outputFailure = recoveryCodecException("recoverable test error", recoverable = true, transient = false)
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        await(stage2, "recovery Stage 2 entry")
        val releaser = Thread { encoder.releaseNow() }
        releaser.start()
        try {
        go.countDown()
        joinThread(releaser, "release")
        waitUntil("recovery settles after release") {
            encoder.lastRecoveryResult == "ABORTED_LIFECYCLE_CHANGED" ||
                encoder.lastRecoveryResult == "ABORTED_STOP_AFTER_PREPARE"
        }
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        for (replacement in encoder.replacements) {
            assertTrue("replacement must be released after release race", replacement.recoveryFake.released.get())
            assertEquals(1, replacement.recoveryFake.releaseCount.get())
        }
        assertNull(encoder.ownership().currentInstance())
        assertFalse(encoder.isRunning)
        } finally { go.countDown() }
    }

    // 9. Replacement preparation failure leaves no falsely active codec generation
    @Test fun replacementPreparationFailureLeavesNoFalselyActiveGeneration() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val failureDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, failPreparation = true) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (!result) failureDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        await(failureDone, "replacement preparation failure")
        waitUntil("recovery failure cleanup") {
            encoder.lastRecoveryResult == "RESET_FAILED_CLEANED"
        }
        assertNull("no active codec instance", encoder.ownership().currentInstance())
        assertFalse("not prepared after failed recovery", encoder.isPrepared())
        assertFalse(encoder.isRunning)
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.partialCodecs.size)
        assertTrue("partial replacement codec must be released", encoder.partialCodecs[0].recoveryFake.released.get())
        assertEquals(1, encoder.partialCodecs[0].recoveryFake.releaseCount.get())
        assertFalse("old codec ownership must not be resurrected", encoder.ownership().owns(encoder.initial, oldGen))
    }

    // 10. Old callbacks after replacement cannot forward data or format evidence
    @Test fun oldCallbacksAfterReplacementCannotForwardDataOrFormat() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        await(recoveryDone, "replacement startup")
        assertEquals(0, encoder.sentFrames.get())
        assertEquals(0, encoder.forwardedFormats.get())
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        cb.onOutputFormatChanged(encoder.initial, encoder.initial.recoveryFake.format)
        cb.onInputBufferAvailable(encoder.initial, 0)
        assertEquals(0, encoder.sentFrames.get())
        assertEquals(0, encoder.forwardedFormats.get())
        assertEquals(1, encoder.ownership().activeExecutionCount())
        encoder.releaseNow()
    }

    // 11. Transient CodecException follows the non-reset policy
    @Test fun transientCodecExceptionFollowsNonResetPolicy() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = RecoveryEncoder(tl)
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("transient test error", recoverable = false, transient = true), oldGen)
        waitUntil("transient policy recorded") { encoder.lastRecoveryResult == "TRANSIENT_IGNORED" }
        assertEquals(0, encoder.resetCalls.get())
        assertFalse(encoder.initial.recoveryFake.released.get())
        assertSame(encoder.initial, encoder.ownership().currentInstance())
        assertEquals(oldGen, encoder.ownership().currentGeneration())
        encoder.releaseNow()
    }

    // 12. Recovery and stop complete within bounded timeouts without deadlock
    @Test fun recoveryAndStopCompleteWithinBoundedTimeout() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = RecoveryEncoder(tl)
        val cb = encoder.prepareAsync()
        val done = CountDownLatch(6)
        repeat(3) {
            Thread {
                repeat(5) { cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo()) }
                encoder.initial.recoveryFake.outputFailure = recoveryCodecException("recoverable test error", recoverable = true, transient = false)
                cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
                done.countDown()
            }.start()
        }
        repeat(3) { Thread { encoder.stopNow(); done.countDown() }.start() }
        assertTrue("recovery/stop deadlock", done.await(8, TimeUnit.SECONDS))
        waitUntil("recovery settles") {
            encoder.lastRecoveryResult != "NOT_STARTED"
        }
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        for (replacement in encoder.replacements) {
            assertTrue(replacement.recoveryFake.released.get())
            assertEquals(1, replacement.recoveryFake.releaseCount.get())
        }
        assertNull(encoder.ownership().currentInstance())
        assertFalse(encoder.isRunning)
    }

    // 13. stopForReset must not hold teardownLock across quiescence waits
    @Test fun stopForResetDoesNotHoldTeardownLockAcrossQuiescence() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val stopReturned = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, quiescenceMs = 100L, onCheckBuffer = {
            entered.countDown()
            await(releaseCheck, "checkBuffer release")
            throw IllegalStateException("failure from admitted callback")
        }) {}
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo()) }
        inFlight.start()
        try {
            await(entered, "admitted callback entry")
            encoder.initial.recoveryFake.outputFailure = recoveryCodecException("recoverable test error", recoverable = true, transient = false)
            cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
            waitUntil("recovery quiescence timed out") { encoder.lastTeardownResult == "TIMED_OUT" }
            val stopper = Thread { encoder.stopNow(); stopReturned.countDown() }
            stopper.start()
            assertTrue("application stop must advance while recovery waits for a callback lease",
                stopReturned.await(3, TimeUnit.SECONDS))
            joinThread(stopper, "application stop")
            releaseCheck.countDown()
            joinThread(inFlight, "admitted callback")
            waitUntil("recovery settles") {
                encoder.lastRecoveryResult == "ABORTED_STOP_AFTER_PREPARE" ||
                    encoder.lastRecoveryResult == "ABORTED_LIFECYCLE_CHANGED"
            }
            assertTrue(encoder.initial.recoveryFake.released.get())
            assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
            for (replacement in encoder.replacements) {
                assertTrue(replacement.recoveryFake.released.get())
                assertEquals(1, replacement.recoveryFake.releaseCount.get())
            }
            assertNull(encoder.ownership().currentInstance())
        } finally { releaseCheck.countDown() }
    }

    // 14. Idle recovery executor is shut down after success and recreated on a later failure
    @Test fun successfulRecoveryShutsDownIdleExecutorAndLaterFailureRecreatesIt() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = RecoveryEncoder(tl)
        val cb = encoder.prepareAsync()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), encoder.generationOfInitial())
        waitUntil("first recovery") { encoder.lastRecoveryResult == "RECOVERED" }
        assertTrue("idle recovery executor must be shut down", encoder.isRecoveryExecutorStopped())
        assertEquals(0, encoder.activeRecoveryTasks())
        val firstReplacement = encoder.replacements[0]
        val secondGen = encoder.ownership().currentGeneration()
        val replacementCb = firstReplacement.recoveryFake.callback.get()!!
        triggerFailure(encoder, replacementCb, firstReplacement, recoveryCodecException("recoverable test error", recoverable = true, transient = false), secondGen)
        waitUntil("second recovery") {
            encoder.resetCalls.get() == 2 && encoder.lastRecoveryResult == "RECOVERED"
        }
        assertTrue("recreated executor must be shut down after success", encoder.isRecoveryExecutorStopped())
        assertEquals(0, encoder.activeRecoveryTasks())
        assertEquals(2, encoder.replacements.size)
        assertSame(encoder.replacements[1], encoder.ownership().currentInstance())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertTrue(firstReplacement.recoveryFake.released.get())
        encoder.releaseNow()
    }

    // 15. Executor rejection is deterministic, safe, and recoverable via recreation
    @Test fun executorRejectionLeavesDeterministicSafeStateAndCanRecreate() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val rejectFirst = AtomicBoolean(true)
        val encoder = object : RecoveryEncoder(tl) {
            override fun createRecoveryExecutor(): ExecutorService {
                if (rejectFirst.compareAndSet(true, false)) {
                    return Executors.newSingleThreadExecutor().also { it.shutdownNow() }
                }
                return super.createRecoveryExecutor()
            }
        }
        val cb = encoder.prepareAsync()
        val firstGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), firstGen)
        waitUntil("rejection recorded") { encoder.lastRecoveryResult == "RECOVERY_EXECUTOR_REJECTED" }
        assertEquals(0, encoder.resetCalls.get())
        assertEquals(0, encoder.activeRecoveryTasks())
        assertTrue(encoder.isRecoveryExecutorStopped())
        assertSame(encoder.initial, encoder.ownership().currentInstance())
        assertEquals(firstGen, encoder.ownership().currentGeneration())
        assertFalse(encoder.initial.recoveryFake.released.get())
        // Explicit fresh preparation advances generation; a subsequent failure
        // safely recreates the single recovery executor.
        assertTrue(encoder.reset())
        val replacement = encoder.replacements[0]
        val secondGen = encoder.ownership().currentGeneration()
        triggerFailure(encoder, replacement.recoveryFake.callback.get()!!, replacement,
            recoveryCodecException("recoverable test error", recoverable = true, transient = false), secondGen)
        waitUntil("recovery recreated executor") { encoder.lastRecoveryResult == "RECOVERED" }
        assertEquals(2, encoder.replacements.size)
        assertTrue(encoder.isRecoveryExecutorStopped())
        encoder.releaseNow()
    }

    // 16. Audio encoder shares the same recovery ownership and generation fence
    @Test fun audioEncoderRecoveryUsesSameLifecycleAndGenerationFence() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val retiredOld = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, audioMode = true,
            onRetirement = { retiredOld.countDown() }) {}
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        await(retiredOld, "audio old codec retirement")
        waitUntil("audio recovery") { encoder.lastRecoveryResult == "RECOVERED" }
        assertEquals(1, encoder.resetCalls.get())
        assertEquals(1, encoder.stopImpCalls.get())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        assertFalse(encoder.ownership().owns(encoder.initial, oldGen))
        assertSame(encoder.replacements[0], encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > oldGen)
        assertTrue(encoder.isRecoveryExecutorStopped())
        encoder.stopNow()
        assertTrue(encoder.replacements[0].recoveryFake.released.get())
        assertNull(encoder.ownership().currentInstance())
    }

    // 17. Callback-thread stop/reset cannot deadlock on its own lease
    @Test fun callbackThreadStopAndResetDoNotDeadlockOnOwnLease() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val callbackDone = CountDownLatch(1)
        val failClosedOnReset = AtomicBoolean(false)
        lateinit var encoder: RecoveryEncoder
        encoder = object : RecoveryEncoder(tl, onCheckBuffer = {
            entered.countDown()
            await(releaseCheck, "checkBuffer release")
            encoder.stopNow()
            assertFalse("codec must not be released under callback's own lease", encoder.initial.recoveryFake.released.get())
            try {
                encoder.reset()
            } catch (expected: IllegalStateException) {
                // ensureRetirementSettled fails closed instead of waiting on own lease.
                failClosedOnReset.set(true)
            }
        }) {}
        val cb = encoder.prepareAsync()
        val failing = Thread {
            try {
                cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
            } finally { callbackDone.countDown() }
        }
        failing.start()
        try {
            await(entered, "callback entry")
            releaseCheck.countDown()
            assertTrue("callback must finish without deadlock", callbackDone.await(5, TimeUnit.SECONDS))
            assertTrue("re-entrant prepare must fail closed", failClosedOnReset.get())
            waitUntil("deferred cleanup completion") {
                encoder.lastTeardownResult == "DEFERRED_QUIESCENT"
            }
            assertTrue(encoder.initial.recoveryFake.released.get())
            assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
            assertEquals(0, encoder.ownership().activeExecutionCount())
        } finally { releaseCheck.countDown() }
    }

    // 18. Quiescence interruption fails closed and preserves interrupt status
    @Test fun quiescenceInterruptionDoesNotReleaseWhileCallbackOwnsLease() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val entered = CountDownLatch(1)
        val releaseCheck = CountDownLatch(1)
        val interruptedFlag = AtomicBoolean(false)
        val encoder = object : RecoveryEncoder(tl, quiescenceMs = 5_000L, onCheckBuffer = {
            entered.countDown()
            await(releaseCheck, "checkBuffer release")
        }) {}
        val cb = encoder.prepareAsync()
        val inFlight = Thread { cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo()) }
        inFlight.start()
        try {
            await(entered, "callback entry")
            val stopper = Thread {
                encoder.stopNow()
                interruptedFlag.set(Thread.currentThread().isInterrupted)
            }
            stopper.start()
            waitUntil("quiescence started") { encoder.ownership().activeExecutionCount() == 1 }
            stopper.interrupt()
            joinThread(stopper, "interrupted stop")
            assertEquals("INTERRUPTED", encoder.lastTeardownResult)
            assertTrue("interrupt status must be preserved", interruptedFlag.get())
            assertFalse("codec must not be released under active lease", encoder.initial.recoveryFake.released.get())
            releaseCheck.countDown()
            joinThread(inFlight, "callback")
            waitUntil("deferred cleanup completion") {
                encoder.lastTeardownResult == "DEFERRED_QUIESCENT"
            }
            assertTrue(encoder.initial.recoveryFake.released.get())
            assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        } finally { releaseCheck.countDown() }
    }

    // 19. Concurrent failures from different generations are fenced
    @Test fun concurrentFailuresFromDifferentGenerationsAreFenced() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val encoder = RecoveryEncoder(tl)
        val oldCb = encoder.prepareAsync()
        val gen1 = encoder.generationOfInitial()
        triggerFailure(encoder, oldCb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), gen1)
        waitUntil("first generation recovered") {
            encoder.lastRecoveryResult == "RECOVERED" && encoder.replacements.size == 1
        }
        val firstReplacement = encoder.replacements[0]
        val gen2 = encoder.ownership().currentGeneration()
        // Stale old-generation callbacks plus a genuine failure of gen2.
        oldCb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        oldCb.onOutputFormatChanged(encoder.initial, encoder.initial.recoveryFake.format)
        triggerFailure(encoder, firstReplacement.recoveryFake.callback.get()!!, firstReplacement,
            recoveryCodecException("recoverable test error", recoverable = true, transient = false), gen2)
        waitUntil("second generation recovered") {
            encoder.resetCalls.get() == 2 && encoder.lastRecoveryResult == "RECOVERED"
        }
        assertEquals(2, encoder.replacements.size)
        assertSame(encoder.replacements[1], encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > gen2)
        assertEquals(0, encoder.sentFrames.get())
        assertEquals(0, encoder.forwardedFormats.get())
        encoder.releaseNow()
    }

    // 20. Release before recovery submission invalidates recovery and shuts down executor
    @Test fun releaseBeforeRecoverySubmissionInvalidatesRecovery() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val stage2 = CountDownLatch(1)
        val go = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl,
            onRecoveryStage2 = { stage2.countDown(); await(go, "release gate") }) {}
        val cb = encoder.prepareAsync()
        encoder.initial.recoveryFake.outputFailure = recoveryCodecException("recoverable test error", recoverable = true, transient = false)
        cb.onOutputBufferAvailable(encoder.initial, 0, bufferInfo())
        try {
            await(stage2, "recovery Stage 2 entry")
            encoder.releaseNow()
        } finally { go.countDown() }
        waitUntil("recovery aborted") {
            encoder.lastRecoveryResult == "ABORTED_LIFECYCLE_CHANGED" ||
                encoder.lastRecoveryResult == "ABORTED_STOP_AFTER_PREPARE"
        }
        assertTrue(encoder.isRecoveryExecutorStopped())
        assertEquals(0, encoder.activeRecoveryTasks())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        for (replacement in encoder.replacements) {
            assertTrue(replacement.recoveryFake.released.get())
            assertEquals(1, replacement.recoveryFake.releaseCount.get())
        }
        assertNull(encoder.ownership().currentInstance())
        assertFalse(encoder.isRunning)
    }

    // 21. Recovery-owned teardown is consumed exactly once (baseline 22483bf reproduction)
    @Test fun recoveryOwnedTeardownIsConsumedExactlyOnceAndRetiresOldCodec() {
        assumeTrue(asyncAvailable())
        val tl = timeline()
        val retiredOld = CountDownLatch(1)
        val recoveryDone = CountDownLatch(1)
        val encoder = object : RecoveryEncoder(tl, onRetirement = { retiredOld.countDown() }) {
            override fun reset(): Boolean {
                val result = super.reset()
                if (result) recoveryDone.countDown()
                return result
            }
        }
        val cb = encoder.prepareAsync()
        val oldGen = encoder.generationOfInitial()
        triggerFailure(encoder, cb, encoder.initial, recoveryCodecException("recoverable test error", recoverable = true, transient = false), oldGen)
        // At baseline 22483bf, stopForReset() returned early because
        // runRecovery() had already set teardownInProgress=true, so this
        // retirement never occurred and the old codec was overwritten.
        await(retiredOld, "old codec beginRetirement")
        await(recoveryDone, "replacement startup")
        assertEquals("QUIESCENT", encoder.lastTeardownResult)
        assertEquals("RECOVERED", encoder.lastRecoveryResult)
        assertEquals(1, encoder.stopImpCalls.get())
        assertTrue(encoder.initial.recoveryFake.released.get())
        assertEquals(1, encoder.initial.recoveryFake.releaseCount.get())
        assertFalse(encoder.ownership().owns(encoder.initial, oldGen))
        assertSame(encoder.replacements[0], encoder.ownership().currentInstance())
        assertTrue(encoder.ownership().currentGeneration() > oldGen)
        assertEquals(0, encoder.ownership().activeExecutionCount())
        assertTrue("old codec must be released before replacement starts",
            tl.indexOf("initial:release") < tl.indexOf("replacement-1:start"))
        // teardown flags must not be stranded by recovery.
        encoder.stopNow()
        assertTrue(encoder.replacements[0].recoveryFake.released.get())
        assertEquals(1, encoder.replacements[0].recoveryFake.releaseCount.get())
        assertNull(encoder.ownership().currentInstance())
    }
}
